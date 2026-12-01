package dev.wxassistant.chat;

import dev.wxassistant.ApiException;
import dev.wxassistant.chat.ConversationTypes.Create;
import dev.wxassistant.chat.ConversationTypes.Detail;
import dev.wxassistant.chat.ConversationTypes.Message;
import dev.wxassistant.chat.ConversationTypes.Summary;
import dev.wxassistant.chat.ConversationTypes.Turn;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@RestController
@RequestMapping("/api/conversations")
class ConversationController {
    private static final Logger log = LoggerFactory.getLogger(ConversationController.class);
    private final ConversationService service;
    private final ExecutorService turns = Executors.newVirtualThreadPerTaskExecutor();

    ConversationController(ConversationService service) {
        this.service = service;
    }

    @GetMapping
    List<Summary> list(Principal principal) {
        return service.webConversations(service.userId(principal.getName()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    Summary create(Principal principal, @RequestBody Create request) {
        return service.createWeb(service.userId(principal.getName()), request);
    }

    @GetMapping("/{id}")
    Detail get(Principal principal, @PathVariable String id) {
        return service.webConversation(service.userId(principal.getName()), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(Principal principal, @PathVariable String id) {
        service.deleteWeb(service.userId(principal.getName()), id);
    }

    @PostMapping(path = "/{id}/turns", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter turn(Principal principal, @PathVariable String id, @RequestBody Turn request) {
        long userId = service.userId(principal.getName());
        service.verifyWebTurn(userId, id, request);
        SseEmitter emitter = new SseEmitter(120_000L);
        AtomicBoolean open = new AtomicBoolean(true);
        emitter.onCompletion(() -> open.set(false));
        emitter.onError(error -> open.set(false));
        emitter.onTimeout(() -> {
            open.set(false);
            emitter.complete();
        });
        turns.execute(() -> {
            try {
                Message message = service.webTurn(userId, id, request,
                        delta -> send(emitter, open, "delta", Map.of("text", delta)));
                send(emitter, open, "done", Map.of("message", message));
            } catch (ApiException rejected) {
                send(emitter, open, "error", Map.of("message", rejected.getMessage()));
            } catch (RuntimeException failed) {
                log.warn("Conversation turn failed: {}", failed.getClass().getSimpleName());
                send(emitter, open, "error", Map.of("message", "这条消息暂时处理失败，请重试。"));
            } finally {
                if (open.getAndSet(false)) {
                    emitter.complete();
                }
            }
        });
        return emitter;
    }

    private static void send(SseEmitter emitter, AtomicBoolean open, String event, Object body) {
        if (open.get()) {
            try {
                emitter.send(SseEmitter.event().name(event).data(body, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException disconnected) {
                open.set(false);
            }
        }
    }

    @PreDestroy
    void stop() {
        turns.shutdownNow();
    }
}
