package dev.wxassistant.knowledge;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
class OperatorOverviewController {
    private final JdbcTemplate jdbc;
    private final RedisConnectionFactory redis;
    private final KnowledgeStore store;
    private final KnowledgeService knowledge;
    private final CityCatalog catalog;

    OperatorOverviewController(JdbcTemplate jdbc, RedisConnectionFactory redis,
                               KnowledgeStore store, KnowledgeService knowledge, CityCatalog catalog) {
        this.jdbc = jdbc;
        this.redis = redis;
        this.store = store;
        this.knowledge = knowledge;
        this.catalog = catalog;
    }

    @GetMapping("/api/admin/overview")
    Overview overview() {
        Health mysql = mysqlHealth();
        Health redis = redisHealth();
        KnowledgeStatus data = mysql == Health.UP ? knowledgeStatus() : null;
        return new Overview(mysql, redis, Instant.now(), data);
    }

    private Health mysqlHealth() {
        try {
            return Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class)) ? Health.UP : Health.DOWN;
        } catch (DataAccessException error) {
            return Health.DOWN;
        }
    }

    private Health redisHealth() {
        try (var connection = redis.getConnection()) {
            return "PONG".equalsIgnoreCase(connection.ping()) ? Health.UP : Health.DOWN;
        } catch (DataAccessException error) {
            return Health.DOWN;
        }
    }

    private KnowledgeStatus knowledgeStatus() {
        try {
            var shared = store.sharedDocumentCounts();
            var statuses = knowledge.cityStatuses();
            var cities = catalog.seeds().stream().map(seed -> new CitySummary(
                    seed.city().name(), statuses.get(seed.city().slug()))).toList();
            return new KnowledgeStatus(shared, cities);
        } catch (DataAccessException error) {
            return null;
        }
    }

    enum Health { UP, DOWN }

    record Overview(Health mysql, Health redis, Instant checkedAt, KnowledgeStatus knowledge) {}
    record KnowledgeStatus(KnowledgeStore.SharedDocumentCounts shared, List<CitySummary> cities) {}
    record CitySummary(String name, KnowledgeService.CityStatus status) {}
}
