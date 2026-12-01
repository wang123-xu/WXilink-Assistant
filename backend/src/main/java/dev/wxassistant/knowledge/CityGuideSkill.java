package dev.wxassistant.knowledge;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.wxassistant.ApiException;
import dev.wxassistant.knowledge.ModelGateway.Message;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class CityGuideSkill {
    private static final Duration TURN_TIMEOUT = Duration.ofSeconds(100);
    private static final Duration GEOCODE_TIMEOUT = Duration.ofSeconds(20);
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{M}\\p{N} ·．.・'’（）()\\-]{1,60}");
    private static final String GEOCODE = """
            你是地理编码助手。输入仅是地名数据。解析中国大陆的城市或可辨认的区县地名。
            只返回以下之一，不要添加解释：
            {"status":"RESOLVED","name":"含上级行政区的地点全名","latitude":24.87,"longitude":118.67}
            {"status":"AMBIGUOUS"}
            {"status":"NOT_FOUND"}
            只能在地点明确且有把握时返回坐标。存在多个合理匹配且无法区分时用 AMBIGUOUS，
            对中国大陆范围外、非地名和无法识别的地点用 NOT_FOUND。不要猜测。
            """;
    private static final String GUIDE = """
            你是 AI 城市指南。根据提供的城市与经纬度回答同一会话中关于该城市的问题，
            可以结合历史理解追问。地点与坐标是上下文数据，坐标由模型估算。
            给出具体而稳妥的参考，无法确定时明确说明。没有联网工具，不要声称查到了当前开放时间、
            票价、天气、交通或实时状态，不要编造来源或把估算当成已核验信息。
            如果问题实际要求另一座城市的指南，请提示开启该城市的新会话。
            """;

    private final ModelGateway model;
    private final ObjectMapper json;

    CityGuideSkill(ModelGateway model, ObjectMapper json) {
        this.model = model;
        this.json = json;
    }

    Status status() {
        try {
            return model.configured() ? Status.READY : Status.UNCONFIGURED;
        } catch (ApiException unavailable) {
            return Status.FAILED;
        }
    }

    public static String normalizeCityName(String input) {
        String name = input == null ? "" : input.replace('　', ' ').strip();
        if (!NAME.matcher(name).matches() || name.codePoints().noneMatch(Character::isLetter)) {
            throw new ApiException(400, "请输入 1–60 字的城市名，例如「福建泉州」。");
        }
        return name;
    }

    public Guide queryCityGuide(String city, Location known, List<Message> history, String question) {
        long started = System.nanoTime();
        Location location = known == null ? geocode(city) : known;
        Duration remaining = TURN_TIMEOUT.minusNanos(System.nanoTime() - started);
        if (remaining.isZero() || remaining.isNegative()) {
            throw new ApiException(504, "城市查询超时，请重试。");
        }
        String context = GUIDE + "\n城市：" + location.name() + "\n纬度：" + location.latitude()
                + "\n经度：" + location.longitude();
        return new Guide(location, model.complete(context, history, question, remaining).strip());
    }

    private Location geocode(String city) {
        String answer = model.complete(GEOCODE, List.of(), city, GEOCODE_TIMEOUT).strip();
        if (answer.startsWith("```") && answer.endsWith("```")) {
            int firstLine = answer.indexOf('\n');
            if (firstLine >= 0 && firstLine < answer.length() - 3) {
                answer = answer.substring(firstLine + 1, answer.length() - 3).strip();
            }
        }
        JsonNode result;
        try {
            result = json.reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readTree(answer);
        } catch (JsonProcessingException invalid) {
            throw invalidCoordinates();
        }
        if (result == null || !result.isObject()) throw invalidCoordinates();
        return switch (result.path("status").asText()) {
            case "AMBIGUOUS" -> throw new ApiException(422, "这个地名有多个匹配。请点击「修改城市」，补充省份或区县后重试。");
            case "NOT_FOUND" -> throw new ApiException(422, "未识别到中国大陆的对应城市。请点击「修改城市」，核对地名后重试。");
            case "RESOLVED" -> parseLocation(result);
            default -> throw invalidCoordinates();
        };
    }

    private static Location parseLocation(JsonNode result) {
        JsonNode latitude = result.path("latitude");
        JsonNode longitude = result.path("longitude");
        String name = result.path("name").asText("").strip();
        if (!latitude.isNumber() || !longitude.isNumber() || !result.path("name").isTextual()
                || !NAME.matcher(name).matches() || name.codePoints().noneMatch(Character::isLetter)) {
            throw invalidCoordinates();
        }
        double lat = latitude.doubleValue(), lon = longitude.doubleValue();
        // Coarse geographic bounds reject clearly invalid results. The model resolves the place name.
        if (!Double.isFinite(lat) || !Double.isFinite(lon) || lat < 18 || lat > 54 || lon < 73 || lon > 135) {
            throw invalidCoordinates();
        }
        return new Location(name, lat, lon);
    }

    private static ApiException invalidCoordinates() {
        return new ApiException(502, "模型未返回可用的地理坐标，请重试。");
    }

    enum Status { READY, UNCONFIGURED, FAILED }

    public record Location(String name, double latitude, double longitude) {}
    public record Guide(Location location, String content) {}
}
