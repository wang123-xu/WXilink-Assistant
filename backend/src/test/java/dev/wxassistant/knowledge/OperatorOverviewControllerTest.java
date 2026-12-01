package dev.wxassistant.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.stream.Collectors;

import static dev.wxassistant.knowledge.KnowledgeService.CityStatus.UNCONFIGURED;
import static dev.wxassistant.knowledge.OperatorOverviewController.Health.DOWN;
import static dev.wxassistant.knowledge.OperatorOverviewController.Health.UP;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OperatorOverviewControllerTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final RedisConnectionFactory redis = mock(RedisConnectionFactory.class);
    private final KnowledgeStore store = mock(KnowledgeStore.class);
    private final KnowledgeService knowledge = mock(KnowledgeService.class);
    private final CityCatalog catalog = new CityCatalog(new ObjectMapper());
    private final OperatorOverviewController controller = new OperatorOverviewController(jdbc, redis, store, knowledge, catalog);

    @Test
    void reportsRedisHealthWhenMysqlIsUnavailable() {
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenThrow(new CannotGetJdbcConnectionException("database unavailable"));
        var connection = mock(RedisConnection.class);
        when(redis.getConnection()).thenReturn(connection);
        when(connection.ping()).thenReturn("PONG");

        var overview = controller.overview();

        assertThat(overview.mysql()).isEqualTo(DOWN);
        assertThat(overview.redis()).isEqualTo(UP);
        assertThat(overview.knowledge()).isNull();
        assertThat(overview.checkedAt()).isNotNull();
        verify(connection).close();
        verifyNoInteractions(store, knowledge);
    }

    @Test
    void returnsKnowledgeStatusWhenRedisIsUnavailable() {
        when(jdbc.queryForObject("SELECT 1", Integer.class)).thenReturn(1);
        when(redis.getConnection()).thenThrow(new RedisConnectionFailureException("cache unavailable"));
        var shared = new KnowledgeStore.SharedDocumentCounts(4, 2, 1, 1);
        when(store.sharedDocumentCounts()).thenReturn(shared);
        when(knowledge.cityStatuses()).thenReturn(catalog.seeds().stream()
                .collect(Collectors.toMap(seed -> seed.city().slug(), seed -> UNCONFIGURED)));

        var overview = controller.overview();

        assertThat(overview.mysql()).isEqualTo(UP);
        assertThat(overview.redis()).isEqualTo(DOWN);
        assertThat(overview.knowledge().shared()).isEqualTo(shared);
        assertThat(overview.knowledge().cities()).hasSize(7).first().isEqualTo(
                new OperatorOverviewController.CitySummary("北京", UNCONFIGURED));
    }
}
