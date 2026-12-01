package dev.wxassistant.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.wxassistant.ApiException;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Supplier;

@Service
public class ModelGateway {
    static final int DIMENSIONS = 1024;
    static final int MAX_BATCH = 10;
    private static final Duration EMBEDDING_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration CHAT_TIMEOUT = Duration.ofSeconds(90);

    private final ObjectMapper json;
    private final String baseUrl;
    private final Supplier<ModelSettings.Effective> settings;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
    private final ScheduledExecutorService streamDeadlines =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("model-stream-deadline").factory());

    @Autowired
    public ModelGateway(
            ObjectMapper json,
            @Value("${assistant.model.base-url:${DASHSCOPE_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}}")
            String baseUrl,
            ModelSettings settings) {
        this(json, baseUrl, settings::read);
    }

    ModelGateway(ObjectMapper json, String baseUrl, String apiKey, String chatModel) {
        this(json, baseUrl, () -> new ModelSettings.Effective(chatModel, apiKey));
    }

    private ModelGateway(ObjectMapper json, String baseUrl, Supplier<ModelSettings.Effective> settings) {
        this.json = json;
        this.baseUrl = baseUrl.strip().replaceAll("/+$", "");
        this.settings = settings;
    }

    public String complete(String system, List<Message> history, String input) {
        return complete(system, history, input, CHAT_TIMEOUT);
    }

    String complete(String system, List<Message> history, String input, Duration timeout) {
        var active = settings.get();
        JsonNode response = requestJson("/chat/completions", chatRequest(active.model(), system, history, input, false), timeout, active.apiKey());
        JsonNode content = response.path("choices").path(0).path("message").path("content");
        if (!content.isTextual() || content.asText().isBlank()) {
            throw invalidResult();
        }
        return content.asText();
    }

    public String stream(String system, List<Message> history, String input, Consumer<String> delta) {
        long start = System.nanoTime();
        var active = settings.get();
        var request = request("/chat/completions", chatRequest(active.model(), system, history, input, true), CHAT_TIMEOUT, "text/event-stream", active.apiKey());
        try {
            var response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                checkStatus(response.statusCode());
                long remaining = Math.max(0, CHAT_TIMEOUT.toNanos() - (System.nanoTime() - start));
                var deadline = streamDeadlines.schedule(() -> closeBody(body), remaining, TimeUnit.NANOSECONDS);
                try (var reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8))) {
                    return readStream(reader, delta);
                } finally {
                    deadline.cancel(false);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (IOException e) {
            throw unavailable();
        }
    }

    private String readStream(BufferedReader reader, Consumer<String> delta) throws IOException {
        var content = new StringBuilder();
        var data = new StringBuilder();
        boolean finished = false;
        for (String line; (line = reader.readLine()) != null; ) {
            if (line.startsWith("data:")) {
                if (!data.isEmpty()) {
                    data.append('\n');
                }
                String value = line.substring(5);
                data.append(value.startsWith(" ") ? value.substring(1) : value);
            } else if (line.isEmpty() && !data.isEmpty()) {
                if ("[DONE]".contentEquals(data)) {
                    finished = true;
                    break;
                }
                JsonNode event = json.readTree(data.toString());
                if (event.hasNonNull("error")) {
                    throw unavailable();
                }
                JsonNode choice = event.path("choices").path(0);
                JsonNode part = choice.path("delta").path("content");
                if (part.isTextual() && !part.textValue().isEmpty()) {
                    content.append(part.textValue());
                    delta.accept(part.textValue());
                }
                finished |= choice.hasNonNull("finish_reason");
                data.setLength(0);
            }
        }
        if (!finished || content.toString().isBlank()) {
            throw invalidResult();
        }
        return content.toString();
    }

    List<byte[]> embed(List<String> texts) {
        if (texts.isEmpty() || texts.size() > MAX_BATCH) {
            throw new IllegalArgumentException("Embedding batch size must be between 1 and " + MAX_BATCH);
        }
        JsonNode response = requestJson("/embeddings", Map.of(
                "model", "text-embedding-v4", "input", texts, "dimensions", DIMENSIONS), EMBEDDING_TIMEOUT, settings.get().apiKey());
        JsonNode data = response.path("data");
        if (!data.isArray() || data.size() != texts.size()) {
            throw invalidResult();
        }
        byte[][] vectors = new byte[texts.size()][];
        for (JsonNode row : data) {
            JsonNode indexNode = row.path("index");
            int index = indexNode.intValue();
            JsonNode embedding = row.path("embedding");
            if (!indexNode.isIntegralNumber() || !indexNode.canConvertToInt() || index < 0 || index >= vectors.length
                    || vectors[index] != null || !embedding.isArray() || embedding.size() != DIMENSIONS) {
                throw invalidResult();
            }
            var bytes = ByteBuffer.allocate(DIMENSIONS * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
            double squaredNorm = 0;
            for (JsonNode component : embedding) {
                float number = component.floatValue();
                if (!component.isNumber() || !Float.isFinite(number)) {
                    throw invalidResult();
                }
                bytes.putFloat(number);
                squaredNorm += (double) number * number;
            }
            if (squaredNorm == 0) {
                throw invalidResult();
            }
            vectors[index] = bytes.array();
        }
        return Arrays.asList(vectors);
    }

    boolean configured() {
        return !settings.get().apiKey().isBlank();
    }

    private Map<String, Object> chatRequest(String chatModel, String system, List<Message> history, String input, boolean stream) {
        List<Message> messages = new ArrayList<>();
        if (system != null && !system.isBlank()) {
            messages.add(new Message("system", system));
        }
        messages.addAll(history);
        messages.add(new Message("user", input));
        return Map.of("model", chatModel, "messages", messages, "stream", stream);
    }

    String probe() {
        var active = settings.get();
        var payload = Map.of("model", active.model(), "messages", List.of(new Message("user", "请只回复 OK。")), "max_tokens", 20);
        var response = requestJson("/chat/completions", payload, Duration.ofSeconds(15), active.apiKey());
        if (!response.path("choices").isArray() || response.path("choices").isEmpty()) throw invalidResult();
        return active.model();
    }

    private JsonNode requestJson(String path, Object payload, Duration timeout, String apiKey) {
        var pending = http.sendAsync(request(path, payload, timeout, "application/json", apiKey),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        try {
            var response = pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
            checkStatus(response.statusCode());
            JsonNode result = json.readTree(response.body());
            if (result == null || !result.isObject() || result.hasNonNull("error")) {
                throw invalidResult();
            }
            return result;
        } catch (InterruptedException e) {
            pending.cancel(true);
            Thread.currentThread().interrupt();
            throw unavailable();
        } catch (TimeoutException e) {
            pending.cancel(true);
            throw timedOut();
        } catch (ExecutionException e) {
            if (e.getCause() instanceof HttpTimeoutException) throw timedOut();
            throw unavailable();
        } catch (IOException e) {
            throw unavailable();
        }
    }

    private HttpRequest request(String path, Object payload, Duration timeout, String accept, String apiKey) {
        if (apiKey.isBlank()) {
            throw new ApiException(503, "模型服务尚未配置，请联系管理员。");
        }
        try {
            return HttpRequest.newBuilder(URI.create(baseUrl + path))
                    .timeout(timeout)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", accept)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(json.writeValueAsBytes(payload)))
                    .build();
        } catch (IOException | IllegalArgumentException e) {
            throw new ApiException(503, "百炼模型服务配置无效。");
        }
    }

    private void checkStatus(int status) {
        if (status == 401 || status == 403) {
            throw new ApiException(503, "百炼模型认证失败，请检查 API 密钥及模型权限。");
        }
        if (status == 429) {
            throw new ApiException(503, "百炼模型服务达到调用限额，请稍后重试。");
        }
        if (status == 504) throw timedOut();
        if (status < 200 || status >= 300) {
            throw unavailable();
        }
    }

    private ApiException timedOut() {
        return new ApiException(504, "百炼模型响应超时，请重试。");
    }

    private ApiException invalidResult() {
        return new ApiException(502, "百炼模型返回的结果不完整，请稍后重试。");
    }

    private ApiException unavailable() {
        return new ApiException(502, "百炼模型服务暂时不可用，请稍后重试。");
    }

    private void closeBody(InputStream body) {
        try {
            body.close();
        } catch (IOException ignored) {
            // A closed response is also the desired result if the peer disconnected first.
        }
    }

    @PreDestroy
    void close() {
        streamDeadlines.shutdownNow();
        http.shutdownNow();
    }

    public record Message(String role, String content) {}
}
