package dev.wxassistant.knowledge;

import dev.wxassistant.ApiException;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;
import redis.clients.jedis.commands.ProtocolCommand;
import redis.clients.jedis.exceptions.JedisDataException;
import redis.clients.jedis.exceptions.JedisException;
import redis.clients.jedis.params.ScanParams;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

@Component
class RedisKnowledgeIndex {
    private static final String INDEX = "wxassistant:knowledge:idx:v2";
    private static final String VECTOR_PREFIX = "wxassistant:knowledge:chunk:v2:";
    private static final String CHECKPOINT = "wxassistant:knowledge:checkpoint:v2";
    private static final String VECTOR = "embedding";
    private static final String SCOPE = "knowledge_scope";
    private static final int RESULTS = 5;
    private static final ProtocolCommand CREATE = command("FT.CREATE");
    private static final ProtocolCommand SEARCH = command("FT.SEARCH");
    private static final ProtocolCommand DROP = command("FT.DROPINDEX");

    private final JedisPool pool;
    private final KnowledgeStore store;
    private final double maxDistance;

    RedisKnowledgeIndex(KnowledgeStore store,
                        @Value("${assistant.redis.url:${spring.data.redis.url:${REDIS_URL:redis://localhost:6379}}}")
                        String url,
                        @Value("${assistant.knowledge.max-distance:0.65}") double maxDistance) {
        if (!Double.isFinite(maxDistance) || maxDistance < 0 || maxDistance > 2) {
            throw new IllegalArgumentException("assistant.knowledge.max-distance must be between 0 and 2");
        }
        var config = new JedisPoolConfig();
        config.setMaxWait(Duration.ofSeconds(2));
        try {
            this.pool = new JedisPool(config, URI.create(url), 2_000);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid assistant.redis.url");
        }
        this.store = store;
        this.maxDistance = maxDistance;
    }

    void refresh() {
        try (Jedis redis = pool.getResource()) {
            refresh(redis);
        } catch (JedisException e) {
            throw unavailable();
        }
    }

    boolean isCurrent() {
        try (Jedis redis = pool.getResource()) {
            KnowledgeStore.IndexState state = store.currentIndexState();
            return previousRevision(redis.get(CHECKPOINT), state.epoch()) == state.revision()
                    && indexedCount(redis) == store.readyCount();
        } catch (JedisException | ApiException e) {
            return false;
        }
    }

    List<String> search(String scope, byte[] vector) {
        String query = scopedQuery(scope);
        try (Jedis redis = pool.getResource()) {
            refresh(redis);
            Object response;
            try {
                response = nearest(redis, vector, query);
            } catch (JedisDataException e) {
                if (!indexMissing(e)) {
                    throw e;
                }
                refresh(redis);
                response = nearest(redis, vector, query);
            }
            return parseMatches(response);
        } catch (JedisException e) {
            throw unavailable();
        }
    }

    static String scopedQuery(String scope) {
        if (!scope.matches("[a-z]{1,32}")) {
            throw new IllegalArgumentException("Invalid knowledge scope");
        }
        return "(@" + SCOPE + ":{" + scope + "})=>[KNN " + RESULTS + " @" + VECTOR + " $query]"
                + "=>{$HYBRID_POLICY: ADHOC_BF; $YIELD_DISTANCE_AS: distance}";
    }

    private Object nearest(Jedis redis, byte[] vector, String query) {
        return redis.sendCommand(SEARCH, utf8(INDEX), utf8(query),
                utf8("RETURN"), utf8("1"), utf8("distance"),
                utf8("SORTBY"), utf8("distance"), utf8("ASC"),
                utf8("PARAMS"), utf8("2"), utf8("query"), vector,
                utf8("LIMIT"), utf8("0"), utf8(Integer.toString(RESULTS)),
                utf8("DIALECT"), utf8("2"));
    }

    private List<String> parseMatches(Object response) {
        if (!(response instanceof List<?> rows) || rows.isEmpty() || !(rows.getFirst() instanceof Long)
                || rows.size() % 2 == 0) {
            throw unavailable();
        }
        List<String> matches = new ArrayList<>(RESULTS);
        for (int i = 1; i < rows.size(); i += 2) {
            String key = redisText(rows.get(i));
            if (!key.startsWith(VECTOR_PREFIX) || !(rows.get(i + 1) instanceof List<?> fields)
                    || fields.size() != 2 || !"distance".equals(redisText(fields.getFirst()))) {
                throw unavailable();
            }
            double distance;
            try {
                distance = Double.parseDouble(redisText(fields.get(1)));
            } catch (NumberFormatException e) {
                throw unavailable();
            }
            if (Double.isFinite(distance) && distance <= maxDistance) {
                matches.add(key.substring(VECTOR_PREFIX.length()));
            }
        }
        return matches;
    }

    private void refresh(Jedis redis) {
        store.withIndexState(state -> {
            String checkpoint = redis.get(CHECKPOINT);
            long indexedRevision = previousRevision(checkpoint, state.epoch());
            long redisCount = indexedCount(redis);
            long readyCount = store.readyCount();
            if (indexedRevision == state.revision() && redisCount == readyCount) {
                if (state.appliedRevision() != state.revision()) {
                    store.markIndexApplied(state.revision());
                }
                return;
            }
            boolean canReplay = redisCount >= 0 && indexedRevision >= state.appliedRevision()
                    && indexedRevision < state.revision();
            if (canReplay) {
                writeBatches(redis, after -> store.indexChangesAfter(indexedRevision, after));
            }
            if (!canReplay || indexedCount(redis) != readyCount) {
                reset(redis, redisCount >= 0);
                writeBatches(redis, store::readyVectorsAfter);
            }
            if (indexedCount(redis) != readyCount) {
                throw unavailable();
            }
            redis.set(CHECKPOINT, state.epoch() + ":" + state.revision());
            store.markIndexApplied(state.revision());
        });
    }

    private long indexedCount(Jedis redis) {
        try {
            Object response = redis.sendCommand(SEARCH, INDEX, "*", "LIMIT", "0", "0", "DIALECT", "2");
            if (response instanceof List<?> values && !values.isEmpty() && values.getFirst() instanceof Long count) {
                return count;
            }
            throw unavailable();
        } catch (JedisDataException e) {
            if (indexMissing(e)) {
                return -1;
            }
            throw e;
        }
    }

    private void reset(Jedis redis, boolean indexExists) {
        redis.del(CHECKPOINT);
        if (indexExists) {
            redis.sendCommand(DROP, INDEX);
        }
        String cursor = ScanParams.SCAN_POINTER_START;
        var params = new ScanParams().match(VECTOR_PREFIX + "*").count(256);
        do {
            var page = redis.scan(cursor, params);
            if (!page.getResult().isEmpty()) {
                redis.del(page.getResult().toArray(String[]::new));
            }
            cursor = page.getCursor();
        } while (!ScanParams.SCAN_POINTER_START.equals(cursor));
        redis.sendCommand(CREATE, INDEX, "ON", "HASH", "PREFIX", "1", VECTOR_PREFIX, "SCHEMA",
                SCOPE, "TAG", "CASESENSITIVE", VECTOR, "VECTOR", "FLAT", "6", "TYPE", "FLOAT32",
                "DIM", Integer.toString(ModelGateway.DIMENSIONS),
                "DISTANCE_METRIC", "COSINE");
    }

    private void writeBatches(Jedis redis, Function<String, List<KnowledgeStore.IndexEntry>> nextPage) {
        String cursor = "";
        while (true) {
            List<KnowledgeStore.IndexEntry> entries = nextPage.apply(cursor);
            if (entries.isEmpty()) {
                return;
            }
            try (var pipe = redis.pipelined()) {
                for (var entry : entries) {
                    String key = VECTOR_PREFIX + entry.id();
                    if (entry.embedding() == null) {
                        pipe.del(key);
                    } else {
                        pipe.hset(utf8(key), Map.of(utf8(VECTOR), entry.embedding(), utf8(SCOPE), utf8(entry.scope())));
                    }
                }
                for (Object result : pipe.syncAndReturnAll()) {
                    if (result instanceof JedisException failure) {
                        throw failure;
                    }
                }
            }
            cursor = entries.getLast().id();
        }
    }

    private long previousRevision(String checkpoint, String epoch) {
        if (checkpoint == null || !checkpoint.startsWith(epoch + ":")) {
            return -1;
        }
        try {
            return Long.parseLong(checkpoint.substring(epoch.length() + 1));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static boolean indexMissing(JedisDataException e) {
        String message = e.getMessage().toLowerCase(Locale.ROOT);
        return message.contains("unknown index") || message.contains("no such index");
    }

    private static String redisText(Object value) {
        if (value instanceof byte[] binary) {
            return new String(binary, StandardCharsets.UTF_8);
        }
        if (value instanceof String text) {
            return text;
        }
        throw unavailable();
    }

    private static ProtocolCommand command(String name) {
        byte[] bytes = utf8(name);
        return () -> bytes;
    }

    private static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static ApiException unavailable() {
        return new ApiException(503, "知识库索引暂时不可用，请稍后重试。");
    }

    @PreDestroy
    void close() {
        pool.close();
    }
}
