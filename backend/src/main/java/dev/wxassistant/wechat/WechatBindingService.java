package dev.wxassistant.wechat;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.github.wechat.ilink.sdk.ILinkClient;
import com.github.wechat.ilink.sdk.core.config.ILinkConfig;
import com.github.wechat.ilink.sdk.core.exception.NotLoginException;
import com.github.wechat.ilink.sdk.core.exception.SessionExpiredException;
import com.github.wechat.ilink.sdk.core.login.LoginContext;
import com.github.wechat.ilink.sdk.core.model.MessageItem;
import com.github.wechat.ilink.sdk.core.model.WeixinMessage;
import dev.wxassistant.ApiException;
import dev.wxassistant.chat.ConversationService;
import dev.wxassistant.chat.ConversationTypes.Message;
import dev.wxassistant.chat.ConversationTypes.Mode;
import dev.wxassistant.chat.ConversationTypes.Plan;
import dev.wxassistant.chat.ConversationTypes.Turn;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
class WechatBindingService {
    private static final Logger log = LoggerFactory.getLogger(WechatBindingService.class);
    private static final Duration LOGIN_TIMEOUT = Duration.ofMinutes(4);
    private static final Pattern COMMAND = Pattern.compile("^/(旅行|知识库|聊天|取消)(?:\\s+|$)");
    private static final int TEXT_ITEM = 1;
    private static final int USER_MESSAGE = 1;
    private static final int REPLY_CHUNK_SIZE = 1500;

    private final JdbcClient jdbc;
    private final ConversationService conversations;
    private final Object lifecycle = new Object();
    private final ConcurrentHashMap<Long, RuntimeBinding> sessions = new ConcurrentHashMap<>();
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    WechatBindingService(JdbcClient jdbc, ConversationService conversations) {
        this.jdbc = jdbc;
        this.conversations = conversations;
    }

    BindingView status(long userId) {
        RuntimeBinding active = sessions.get(userId);
        if (active != null) {
            Status status = status(active);
            return new BindingView(status, status == Status.WAITING || status == Status.SCANNED ? active.qr : null);
        }
        return new BindingView(persisted(userId) == null ? Status.UNBOUND : Status.OFFLINE, null);
    }

    BindingView start(long userId) {
        RuntimeBinding previous;
        RuntimeBinding fresh;
        synchronized (lifecycle) {
            previous = sessions.get(userId);
            if (previous != null) {
                Status current = status(previous);
                if (current == Status.ONLINE || current == Status.WAITING || current == Status.SCANNED) {
                    return status(userId);
                }
            }
            ILinkConfig config = ILinkConfig.builder()
                    .connectTimeoutMs(7000)
                    .loginTimeoutMs(LOGIN_TIMEOUT.toMillis())
                    .heartbeatEnabled(false)
                    .autoReconnectEnabled(false)
                    .build();
            fresh = new RuntimeBinding(userId, ILinkClient.builder().config(config).build());
            sessions.put(userId, fresh);
        }
        if (previous != null) {
            close(previous);
        }
        try {
            fresh.qr = fresh.client.executeLogin();
            if (fresh.qr == null || fresh.qr.isBlank()) {
                throw new IllegalStateException("Empty QR response");
            }
            fresh.client.getLoginFuture().whenCompleteAsync((context, error) -> loginCompleted(fresh, context, error), workers);
            return status(userId);
        } catch (RuntimeException failed) {
            expire(fresh, Status.EXPIRED);
            throw new ApiException(502, "微信二维码暂时无法获取，请稍后重试。");
        }
    }

    void unbind(long userId) {
        RuntimeBinding active;
        synchronized (lifecycle) {
            jdbc.sql("DELETE FROM wechat_bindings WHERE user_id = :user").param("user", userId).update();
            active = sessions.remove(userId);
        }
        if (active != null) {
            close(active);
        }
    }

    private Status status(RuntimeBinding binding) {
        if (binding.state != Status.WAITING) {
            return binding.state;
        }
        if (!Instant.now().isBefore(binding.expiresAt)) {
            return Status.EXPIRED;
        }
        return switch (binding.client.getLoginStatus().getStatus()) {
            case SCANNED -> Status.SCANNED;
            case EXPIRED, ERROR -> Status.EXPIRED;
            default -> Status.WAITING;
        };
    }

    private void loginCompleted(RuntimeBinding binding, LoginContext context, Throwable error) {
        if (error != null || context == null || context.getUserId() == null || context.getUserId().isBlank()
                || context.getBotId() == null || context.getBotId().isBlank()) {
            expire(binding, Status.EXPIRED);
            return;
        }
        String senderKey = senderKey(context.getUserId());
        boolean accepted = false;
        synchronized (lifecycle) {
            if (sessions.get(binding.userId) != binding || binding.closed.get() || status(binding) == Status.EXPIRED) {
                return;
            }
            try {
                SavedBinding saved = persisted(binding.userId);
                Mode previousMode = saved != null && saved.senderKey().equals(senderKey) ? saved.mode() : Mode.CHAT;
                if (saved == null) {
                    jdbc.sql("INSERT INTO wechat_bindings(user_id, sender_key, mode) VALUES (:user, :sender, :mode)")
                            .param("user", binding.userId).param("sender", senderKey).param("mode", previousMode.name())
                            .update();
                } else {
                    jdbc.sql("UPDATE wechat_bindings SET sender_key = :sender, mode = :mode WHERE user_id = :user")
                            .param("user", binding.userId).param("sender", senderKey).param("mode", previousMode.name())
                            .update();
                }
                binding.sender = context.getUserId();
                binding.senderKey = senderKey;
                binding.botId = context.getBotId();
                binding.mode = previousMode;
                binding.qr = null;
                binding.state = Status.ONLINE;
                accepted = true;
            } catch (DuplicateKeyException alreadyBound) {
                log.info("WeChat identity is already bound");
            } catch (RuntimeException failed) {
                log.warn("WeChat binding could not be saved: {}", failed.getClass().getSimpleName());
            }
        }
        if (accepted) {
            workers.execute(() -> poll(binding));
        } else {
            expire(binding, Status.EXPIRED);
        }
    }

    private SavedBinding persisted(long userId) {
        return jdbc.sql("SELECT sender_key, mode FROM wechat_bindings WHERE user_id = :user")
                .param("user", userId).query((row, index) ->
                        new SavedBinding(row.getString("sender_key"), Mode.valueOf(row.getString("mode"))))
                .optional().orElse(null);
    }

    private boolean online(RuntimeBinding binding) {
        return binding.state == Status.ONLINE && !binding.closed.get() && sessions.get(binding.userId) == binding;
    }

    private void poll(RuntimeBinding binding) {
        int failures = 0;
        try {
            while (online(binding) && !Thread.currentThread().isInterrupted()) {
                try {
                    for (WeixinMessage incoming : binding.client.getUpdates()) {
                        if (!online(binding)) {
                            return;
                        }
                        process(binding, incoming);
                    }
                    failures = 0;
                } catch (SessionExpiredException | NotLoginException expired) {
                    expire(binding, Status.OFFLINE);
                    return;
                } catch (IOException | RuntimeException transientFailure) {
                    if (++failures >= 5) {
                        expire(binding, Status.OFFLINE);
                        return;
                    }
                    log.warn("WeChat poll failed: {}", transientFailure.getClass().getSimpleName());
                }
                Thread.sleep(Duration.ofSeconds(failures == 0 ? 1 : 2L * failures));
            }
        } catch (InterruptedException closing) {
            Thread.currentThread().interrupt();
        }
    }

    private void process(RuntimeBinding binding, WeixinMessage incoming) throws IOException {
        String input = inboundText(incoming, binding.sender, binding.botId);
        if (input == null || !claim(binding, incoming.getMessage_id())) {
            return;
        }
        String reply;
        try {
            reply = respond(binding, incoming.getMessage_id(), input);
        } catch (ApiException invalid) {
            reply = invalid.getMessage();
        } catch (RuntimeException failed) {
            log.warn("WeChat turn failed: {}", failed.getClass().getSimpleName());
            reply = "这条消息暂时处理失败，请重新发送。";
        }
        for (int start = 0; online(binding) && start < reply.length();) {
            int end = Math.min(start + REPLY_CHUNK_SIZE, reply.length());
            if (Character.isHighSurrogate(reply.charAt(end - 1)) && end < reply.length()) {
                end--;
            }
            binding.client.sendText(binding.sender, reply.substring(start, end));
            start = end;
        }
    }

    static String inboundText(WeixinMessage incoming, String sender, String botId) {
        if (incoming == null || incoming.getMessage_id() == null || !sender.equals(incoming.getFrom_user_id())
                || (incoming.getMessage_type() != null && incoming.getMessage_type() != USER_MESSAGE)
                || (incoming.getTo_user_id() != null && !botId.equals(incoming.getTo_user_id()))
                || incoming.getContext_token() == null || incoming.getContext_token().isBlank()
                || incoming.getItem_list() == null) {
            return null;
        }
        StringBuilder text = new StringBuilder();
        for (MessageItem item : incoming.getItem_list()) {
            if (item != null && item.getType() == TEXT_ITEM && item.getText_item() != null
                    && item.getText_item().getText() != null && !item.getText_item().getText().isBlank()) {
                if (!text.isEmpty()) {
                    text.append('\n');
                }
                text.append(item.getText_item().getText().strip());
            }
        }
        return text.isEmpty() ? null : text.toString();
    }

    private boolean claim(RuntimeBinding binding, long messageId) {
        try {
            int inserted = jdbc.sql("""
                    INSERT INTO wechat_receipts(user_id, sender_key, message_id)
                    SELECT user_id, sender_key, :message FROM wechat_bindings
                    WHERE user_id = :user AND sender_key = :sender
                    """).param("user", binding.userId).param("sender", binding.senderKey).param("message", messageId)
                    .update();
            return inserted == 1 && online(binding);
        } catch (DuplicateKeyException duplicate) {
            return false;
        }
    }

    private String respond(RuntimeBinding binding, long messageId, String input) {
        Matcher command = COMMAND.matcher(input);
        Mode mode = binding.mode;
        String content = input;
        if (command.find()) {
            content = input.substring(command.end()).strip();
            mode = switch (command.group(1)) {
                case "旅行", "取消" -> Mode.TRAVEL;
                case "知识库" -> Mode.KNOWLEDGE;
                default -> Mode.CHAT;
            };
            if ("取消".equals(command.group(1))) {
                content = "/取消";
            }
        } else if (mode == Mode.CHAT && conversations.isTravelRequest(input)) {
            mode = Mode.TRAVEL;
        }
        if (content.isEmpty()) {
            switchMode(binding, mode);
            return switch (mode) {
                case TRAVEL -> "你想去哪里旅行，计划玩几天？";
                case KNOWLEDGE -> "已切换到知识库问答。请发送你的问题。";
                case CHAT -> "已切换到普通聊天。请发送你的消息。";
                case CITY, CITY_GUIDE -> throw new IllegalStateException("City conversations are only supported on the web");
            };
        }
        String id = conversations.wechatConversation(binding.userId, binding.senderKey, mode);
        Message message = conversations.wechatTurn(binding.userId, id, new Turn(content, "wx:" + messageId));
        switchMode(binding, mode == Mode.TRAVEL && conversations.isTravelCancellation(content) ? Mode.CHAT : mode);
        return formatReply(message);
    }

    private void switchMode(RuntimeBinding binding, Mode mode) {
        if (binding.mode != mode) {
            synchronized (lifecycle) {
                if (online(binding)) {
                    jdbc.sql("UPDATE wechat_bindings SET mode = :mode WHERE user_id = :user AND sender_key = :sender")
                            .param("mode", mode.name()).param("user", binding.userId)
                            .param("sender", binding.senderKey).update();
                    binding.mode = mode;
                }
            }
        }
    }

    static String formatReply(Message message) {
        StringBuilder reply = new StringBuilder(message.content());
        Plan plan = message.plan();
        if (plan != null) {
            reply.append("\n\n").append(plan.destination()).append(" · ").append(plan.days().size()).append(" 天");
            if (plan.railSummary() != null && !plan.railSummary().isBlank()) {
                reply.append("\n").append(plan.railSummary());
            }
            plan.days().forEach(day -> {
                reply.append("\n第 ").append(day.day()).append(" 天 · ").append(day.title());
                day.activities().forEach(activity -> reply.append("\n- ").append(activity));
            });
            reply.append("\n\n预计总支出：").append(yuan(plan.totalEstimatedCny()));
            plan.budget().forEach(item -> reply.append("\n- ").append(item.item())
                    .append(" ").append(yuan(item.estimatedCny())));
            var context = plan.budgetContext();
            if (context != null) {
                reply.append("\n").append(context.people()).append(" 人合计 · ")
                        .append(context.railCents() == null ? "仅目的地开销" : "含已计铁路费用");
                if (context.amountCents() != null) {
                    long groupCents = context.amountCents() * (context.perPerson() ? context.people() : 1);
                    reply.append("\n").append(context.hardCap() ? "预算上限：" : "参考预算：").append(yuan(groupCents / 100.0));
                    if (context.perPerson()) reply.append("（每人 ").append(yuan(context.amountCents() / 100.0)).append("）");
                }
                if (context.deficitCents() > 0) reply.append("\n超出预算：").append(yuan(context.deficitCents() / 100.0));
                else if (context.remainingCents() != null) reply.append("\n预算结余：").append(yuan(context.remainingCents() / 100.0));
            }
        }
        if (message.citations() != null && !message.citations().isEmpty()) {
            reply.append("\n\n资料来源");
            for (int i = 0; i < message.citations().size(); i++) {
                var source = message.citations().get(i);
                reply.append("\n[").append(i + 1).append("] ").append(source.title()).append(" · ").append(source.location());
            }
        }
        if (message.travel() != null && message.travel().options() != null && !message.travel().options().isEmpty()) {
            reply.append("\n\n回复编号选择");
            var options = message.travel().options();
            for (int i = 0; i < options.size(); i++) {
                reply.append("\n").append(i + 1).append(". ").append(options.get(i));
            }
        }
        return reply.toString();
    }

    private static String yuan(double amount) {
        BigDecimal value = BigDecimal.valueOf(amount).stripTrailingZeros();
        return (value.scale() == 1 ? value.setScale(2) : value).toPlainString() + " 元";
    }

    @Scheduled(fixedDelay = 30_000)
    void expireUnusedCodes() {
        for (RuntimeBinding binding : sessions.values()) {
            if (binding.state == Status.WAITING && status(binding) == Status.EXPIRED) {
                expire(binding, Status.EXPIRED);
            }
        }
    }

    private void expire(RuntimeBinding binding, Status state) {
        synchronized (lifecycle) {
            if (state == Status.EXPIRED && binding.state == Status.ONLINE) {
                return;
            }
            binding.state = state;
            binding.qr = null;
        }
        close(binding);
    }

    private static void close(RuntimeBinding binding) {
        if (binding.closed.compareAndSet(false, true)) {
            try {
                binding.client.close();
            } catch (RuntimeException failed) {
                log.warn("WeChat client could not be closed: {}", failed.getClass().getSimpleName());
            }
        }
    }

    @PreDestroy
    void stop() {
        sessions.values().forEach(WechatBindingService::close);
        sessions.clear();
        workers.shutdownNow();
    }

    enum Status { UNBOUND, WAITING, SCANNED, ONLINE, OFFLINE, EXPIRED }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record BindingView(Status status, String qrContent) {}

    private record SavedBinding(String senderKey, Mode mode) {}

    private static class RuntimeBinding {
        final long userId;
        final ILinkClient client;
        final Instant expiresAt = Instant.now().plus(LOGIN_TIMEOUT);
        final AtomicBoolean closed = new AtomicBoolean();
        volatile Status state = Status.WAITING;
        volatile String qr;
        volatile String sender;
        volatile String senderKey;
        volatile String botId;
        volatile Mode mode;

        RuntimeBinding(long userId, ILinkClient client) {
            this.userId = userId;
            this.client = client;
        }
    }

    private static String senderKey(String sender) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(sender.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable", unavailable);
        }
    }
}
