package dev.wxassistant.chat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
class RailMcpClient implements RailGateway {
    private static final String VERSION = "2025-03-26";
    private static final Map<String, String> SEATS = Map.ofEntries(
            Map.entry("business", "商务座"), Map.entry("special", "特等座"), Map.entry("first_class", "一等座"),
            Map.entry("second_class", "二等座"), Map.entry("hard_seat", "硬座"), Map.entry("soft_seat", "软座"),
            Map.entry("hard_sleeper", "硬卧"), Map.entry("soft_sleeper", "软卧"), Map.entry("no_seat", "无座"),
            Map.entry("deluxe_soft_sleeper", "高级软卧"), Map.entry("advanced_soft_sleeper", "高级软卧"),
            Map.entry("moving_sleeper", "动卧"), Map.entry("first_sleeper", "一等卧"),
            Map.entry("second_sleeper", "二等卧"), Map.entry("premium_first_class", "优选一等座"));

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper json;
    private final URI endpoint;

    RailMcpClient(ObjectMapper json, @Value("${TRAIN_MCP_URL:http://127.0.0.1:8000/mcp}") String endpoint) {
        this.json = json;
        this.endpoint = URI.create(endpoint);
    }

    @Override
    public List<Station> stations(String query) {
        JsonNode rows = call("search-stations", Map.of("query", query, "limit", 12)).path("stations");
        if (!rows.isArray()) throw new Unavailable(true);
        var result = new ArrayList<Station>();
        for (JsonNode row : rows) {
            if (!row.path("name").asText().isBlank() && !row.path("code").asText().isBlank())
                result.add(new Station(row.path("name").asText(), row.path("code").asText()));
        }
        if (!rows.isEmpty() && result.isEmpty()) throw new Unavailable(true);
        return result.stream().distinct().toList();
    }

    @Override
    public List<Train> trains(String from, String to, String date) {
        JsonNode data = call("query-tickets", Map.of("from_station", from, "to_station", to, "train_date", date));
        if (!data.path("train_date").asText().equals(date) || !data.path("trains").isArray()) throw new Unavailable(true);
        List<Train> result = new ArrayList<>();
        for (JsonNode row : data.path("trains")) {
            if (!row.path("from_station").asText().equals(from) || !row.path("to_station").asText().equals(to)) continue;
            String code = row.path("train_no").asText(), departure = row.path("start_time").asText();
            String arrival = row.path("arrive_time").asText(), duration = row.path("duration").asText();
            if (code.isBlank() || !departure.matches("\\d{2}:\\d{2}") || !arrival.matches("\\d{2}:\\d{2}"))
                throw new Unavailable(true);
            Map<String, String> seats = new LinkedHashMap<>();
            row.path("seats").fields().forEachRemaining(e -> {
                String label = SEATS.getOrDefault(e.getKey(), e.getKey());
                seats.put(label, e.getValue().asText());
            });
            result.add(new Train(code, from, to, departure, arrival, duration, seats));
        }
        return result;
    }

    @Override
    public Map<String, Long> prices(Train train, String date) {
        JsonNode data = call("query-ticket-price", Map.of("from_station", train.from(), "to_station", train.to(),
                "train_date", date, "train_code", train.code(), "purpose_codes", "ADULT"));
        if (!data.path("train_date").asText().equals(date) || !data.path("data").isArray()) throw new Unavailable(true);
        Map<String, Long> prices = new LinkedHashMap<>();
        for (JsonNode row : data.path("data")) {
            if (!row.path("train_code").asText().equals(train.code()) || !row.path("from_station").asText().equals(train.from())
                    || !row.path("to_station").asText().equals(train.to()) || !row.path("start_time").asText().equals(train.departure())) continue;
            row.path("prices").fields().forEachRemaining(e -> {
                Long amount = RailGateway.cents(e.getValue().asText());
                if (amount != null) prices.put(e.getKey(), amount);
            });
        }
        return prices;
    }

    private JsonNode call(String tool, Map<String, ?> args) {
        String session = null;
        try {
            var init = send(null, Map.of("jsonrpc", "2.0", "id", 1, "method", "initialize", "params", Map.of(
                    "protocolVersion", VERSION, "capabilities", Map.of(),
                    "clientInfo", Map.of("name", "wxilink-travel", "version", "1"))));
            JsonNode info = body(init);
            if (!VERSION.equals(info.path("result").path("protocolVersion").asText())) throw new Unavailable(true);
            session = init.headers().firstValue("mcp-session-id").orElse(null);
            send(session, Map.of("jsonrpc", "2.0", "method", "notifications/initialized"));
            JsonNode envelope = body(send(session, Map.of("jsonrpc", "2.0", "id", 2, "method", "tools/call",
                    "params", Map.of("name", tool, "arguments", args))));
            JsonNode result = envelope.path("result");
            String raw = result.path("content").path(0).path("text").asText();
            if (envelope.has("error") || result.path("isError").asBoolean()) throw unavailable(envelope.toString());
            JsonNode data = result.path("structuredContent");
            if (!data.isObject()) data = json.readTree(raw);
            if (data == null || !data.path("success").asBoolean()) throw unavailable(raw);
            return data;
        } catch (IOException problem) {
            throw new Unavailable(true);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Unavailable(true);
        } finally {
            if (session != null) {
                http.sendAsync(request(session).DELETE().build(), HttpResponse.BodyHandlers.discarding())
                        .exceptionally(ignored -> null);
            }
        }
    }

    private static Unavailable unavailable(String reason) {
        boolean restricted = reason.matches("(?is).*(?:403|429|401|禁止|限流|拒绝|频繁|denied|forbidden|unauthorized|rate.limit).*");
        return new Unavailable(!restricted);
    }

    private JsonNode body(HttpResponse<String> response) throws IOException {
        String data = response.body();
        if (response.headers().firstValue("content-type").orElse("").contains("text/event-stream")) {
            data = data.lines().filter(line -> line.startsWith("data:")).map(line -> line.substring(5).strip())
                    .filter(line -> !line.isBlank()).reduce((first, second) -> second).orElse("");
        }
        JsonNode node = json.readTree(data);
        if (node == null) throw new Unavailable(true);
        return node;
    }

    private HttpRequest.Builder request(String session) {
        var builder = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(14))
                .header("Accept", "application/json, text/event-stream").header("Content-Type", "application/json");
        if (session != null) builder.header("mcp-session-id", session).header("MCP-Protocol-Version", VERSION);
        return builder;
    }

    private HttpResponse<String> send(String session, Map<String, ?> payload) throws IOException, InterruptedException {
        var response = http.send(request(session).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload))).build(),
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() / 100 != 2) throw unavailable(Integer.toString(response.statusCode()));
        return response;
    }
}
