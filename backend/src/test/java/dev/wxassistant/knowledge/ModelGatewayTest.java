package dev.wxassistant.knowledge;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.wxassistant.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ModelGatewayTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;
    private ModelGateway model;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        model = new ModelGateway(mapper, "http://127.0.0.1:" + server.getAddress().getPort(), "fake-key", "qwen-test");
        server.start();
    }

    @AfterEach
    void stopServer() {
        model.close();
        server.stop(0);
    }

    @Test
    void restoresBatchOrderAndSerializesFloat32VectorsForRedis() {
        var sent = new AtomicReference<JsonNode>();
        var response = mapper.createObjectNode();
        var embeddings = response.putArray("data");
        for (int i = 1; i >= 0; i--) {
            var row = embeddings.addObject().put("index", i);
            var values = row.putArray("embedding");
            values.add(i + 0.25);
            for (int dimension = 1; dimension < ModelGateway.DIMENSIONS; dimension++) {
                values.add(0);
            }
        }
        server.createContext("/embeddings", exchange -> {
            sent.set(mapper.readTree(exchange.getRequestBody()));
            reply(exchange, "application/json", response.toString());
        });
        var vectors = model.embed(List.of("甲", "乙"));
        assertThat(sent.get().path("model").asText()).isEqualTo("text-embedding-v4");
        assertThat(sent.get().path("dimensions").asInt()).isEqualTo(1024);
        assertThat(sent.get().path("input").get(0).asText()).isEqualTo("甲");
        assertThat(vectors).allSatisfy(vector -> assertThat(vector).hasSize(4096));
        assertThat(ByteBuffer.wrap(vectors.get(0)).order(ByteOrder.LITTLE_ENDIAN).getFloat()).isEqualTo(0.25F);
        assertThat(ByteBuffer.wrap(vectors.get(1)).order(ByteOrder.LITTLE_ENDIAN).getFloat()).isEqualTo(1.25F);
    }

    @Test
    void onlyEmitsVisibleDeltasAndRequiresATerminalEvent() {
        var sent = new AtomicReference<JsonNode>();
        var body = new AtomicReference<>("""
                : first heartbeat

                data: {"choices":[{"delta":{"reasoning_content":"内部推理"}}]}

                data: {"choices":[{"delta":{"content":"杭州"}}]}

                data: {"choices":[{"delta":{"content":"西湖"}}]}

                data: [DONE]

                """);
        server.createContext("/chat/completions", exchange -> {
            sent.set(mapper.readTree(exchange.getRequestBody()));
            reply(exchange, "text/event-stream", body.get());
        });
        var deltas = new ArrayList<String>();
        String answer = model.stream("系统规则", List.of(new ModelGateway.Message("assistant", "上次回复")), "用户消息",
                deltas::add);
        assertThat(answer).isEqualTo("杭州西湖");
        assertThat(deltas).containsExactly("杭州", "西湖");
        assertThat(sent.get().path("model").asText()).isEqualTo("qwen-test");
        assertThat(sent.get().path("stream").asBoolean()).isTrue();
        assertThat(sent.get().path("messages").get(0).path("role").asText()).isEqualTo("system");
        assertThat(sent.get().path("messages").get(2).path("content").asText()).isEqualTo("用户消息");

        body.set("data: {\"choices\":[{\"delta\":{\"content\":\"截断\"}}]}\n\n");
        assertThatThrownBy(() -> model.stream("", List.of(), "继续", ignored -> {}))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.status()).isEqualTo(502));
    }

    private static void reply(HttpExchange exchange, String contentType, String text) throws IOException {
        try (exchange) {
            byte[] response = text.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
        }
    }
}
