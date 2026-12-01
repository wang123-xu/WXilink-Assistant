package dev.wxassistant.knowledge;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.wxassistant.ApiException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
public class CityCatalog {
    private static final Set<String> SLUGS = Set.of(
            "beijing", "shanghai", "nanjing", "chengdu", "wuhan", "tianjin", "shenzhen");
    private final ObjectMapper json;
    private final Map<String, Seed> seeds;

    CityCatalog(ObjectMapper json) {
        this.json = json;
        try (var input = new ClassPathResource("cities/catalog.json").getInputStream()) {
            List<City> cities = json.readValue(input, new TypeReference<>() {});
            var loaded = new LinkedHashMap<String, Seed>();
            for (City city : cities) {
                validate(city);
                byte[] content = json.writeValueAsBytes(city);
                String id = UUID.nameUUIDFromBytes(
                        ("wxassistant:city:" + city.slug()).getBytes(StandardCharsets.UTF_8)).toString();
                String version = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
                if (loaded.putIfAbsent(city.slug(), new Seed(id, version, city, content)) != null) {
                    throw new IllegalStateException("Duplicate catalog city " + city.slug());
                }
            }
            if (!loaded.keySet().equals(SLUGS)) {
                throw new IllegalStateException("City catalog does not contain the seven supported cities");
            }
            seeds = Collections.unmodifiableMap(loaded);
        } catch (IOException | NoSuchAlgorithmException e) {
            throw new IllegalStateException("Cannot read bundled city catalog", e);
        }
    }

    public City require(String slug) {
        return seed(slug).city();
    }

    Seed seed(String slug) {
        Seed seed = seeds.get(slug);
        if (seed == null) {
            throw new ApiException(404, "这座城市暂未收录。");
        }
        return seed;
    }

    List<Seed> seeds() {
        return List.copyOf(seeds.values());
    }

    List<DocumentText.Part> parts(byte[] content) {
        City city;
        try {
            city = json.readValue(content, City.class);
        } catch (IOException e) {
            throw new IllegalStateException("Invalid persisted city seed", e);
        }
        return city.sections().stream().flatMap(section -> section.items().stream().map(item ->
                new DocumentText.Part(section.topic() + " · 核实于 " + item.verifiedAt(),
                        item.title() + "\n" + item.text(), item.sourceTitle(), item.sourceUrl()))).toList();
    }

    private static void validate(City city) {
        if (city.slug() == null || !SLUGS.contains(city.slug())
                || !present(city.name(), 60) || !present(city.landmark(), 120)
                || !present(city.summary(), 2_000) || city.sections() == null || city.sections().size() != 5) {
            throw new IllegalStateException("Invalid catalog city " + city.slug());
        }
        var topics = new HashSet<String>();
        for (Section section : city.sections()) {
            if (!present(section.topic(), 80) || !topics.add(section.topic())
                    || section.items() == null || section.items().isEmpty()) {
                throw new IllegalStateException("Invalid catalog section " + city.slug() + "/" + section.topic());
            }
            for (Item item : section.items()) {
                if (!present(item.title(), 240) || !present(item.text(), 4_000) || !present(item.sourceTitle(), 240)
                        || !present(item.sourceUrl(), 2_048) || !isWebUrl(item.sourceUrl())) {
                    throw new IllegalStateException("Invalid catalog item " + city.slug() + "/" + item.title());
                }
                LocalDate.parse(item.verifiedAt());
            }
        }
    }

    private static boolean present(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength;
    }

    private static boolean isWebUrl(String source) {
        URI url = URI.create(source);
        return ("https".equals(url.getScheme()) || "http".equals(url.getScheme())) && url.getHost() != null;
    }

    public record City(String slug, String name, String landmark, String summary, List<Section> sections) {}

    public record Section(String topic, List<Item> items) {}

    public record Item(String title, String text, String sourceTitle, String sourceUrl, String verifiedAt) {}

    record Seed(String id, String version, City city, byte[] content) {}

}
