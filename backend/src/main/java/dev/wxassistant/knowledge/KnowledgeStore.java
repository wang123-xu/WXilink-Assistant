package dev.wxassistant.knowledge;

import dev.wxassistant.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

@Repository
class KnowledgeStore {
    static final String SHARED = "shared";
    private static final String DOCUMENT_FIELDS = "id, title, status, error, updated_at";
    private static final RowMapper<KnowledgeService.Document> DOCUMENT_MAPPER = (row, number) ->
            new KnowledgeService.Document(row.getString("id"), row.getString("title"), row.getString("status"),
                    row.getString("error"), row.getTimestamp("updated_at").toInstant());
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final TransactionTemplate independentTransaction;

    KnowledgeStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
        this.independentTransaction = new TransactionTemplate(transactionManager);
        this.independentTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    List<KnowledgeService.Document> documents() {
        return jdbc.query("SELECT " + DOCUMENT_FIELDS + " FROM knowledge_documents"
                        + " WHERE knowledge_scope = 'shared' ORDER BY created_at DESC, id",
                DOCUMENT_MAPPER);
    }

    SharedDocumentCounts sharedDocumentCounts() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS total,
                    COUNT(CASE WHEN status = 'READY' THEN 1 END) AS ready,
                    COUNT(CASE WHEN status IN ('QUEUED', 'PROCESSING') THEN 1 END) AS pending,
                    COUNT(CASE WHEN status = 'FAILED' THEN 1 END) AS failed
                FROM knowledge_documents WHERE knowledge_scope = 'shared'
                """, (row, number) -> new SharedDocumentCounts(
                        row.getLong("total"), row.getLong("ready"), row.getLong("pending"), row.getLong("failed")));
    }

    record SharedDocumentCounts(long total, long ready, long pending, long failed) {}

    KnowledgeService.Document create(String title, byte[] content) {
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO knowledge_documents (id, title, original_file, status) VALUES (?, ?, ?, 'QUEUED')",
                id, title, content);
        return document(id);
    }

    KnowledgeService.Document retry(String id) {
        return transaction.execute(ignored -> {
            int changed = jdbc.update("""
                    UPDATE knowledge_documents
                    SET status = 'QUEUED', error = NULL, updated_at = CURRENT_TIMESTAMP(6)
                    WHERE id = ? AND knowledge_scope = 'shared' AND status = 'FAILED'
                    """, id);
            KnowledgeService.Document document = document(id);
            if (changed == 0) {
                throw new ApiException(409, "只有处理失败的文档可以重试。");
            }
            return document;
        });
    }

    void delete(String id) {
        transaction.executeWithoutResult(ignored -> {
            IndexState state = lockIndexState();
            List<String> chunks = jdbc.queryForList("SELECT id FROM knowledge_chunks WHERE document_id = ?",
                    String.class, id);
            if (jdbc.update("DELETE FROM knowledge_documents WHERE id = ? AND knowledge_scope = 'shared'", id) == 0) {
                throw new ApiException(404, "文档不存在。");
            }
            publishChanges(state, chunks);
        });
    }

    void syncCitySeeds(List<CityCatalog.Seed> seeds) {
        transaction.executeWithoutResult(ignored -> {
            IndexState state = lockIndexState();
            var removedChunks = new ArrayList<String>();
            for (var seed : seeds) {
                var saved = jdbc.queryForList("SELECT seed_version FROM knowledge_documents WHERE id = ?",
                        String.class, seed.id());
                String title = seed.city().name() + "城市知识库";
                if (saved.isEmpty()) {
                    jdbc.update("""
                            INSERT INTO knowledge_documents
                                (id, title, original_file, status, knowledge_scope, seed_version)
                            VALUES (?, ?, ?, 'QUEUED', ?, ?)
                            """, seed.id(), title, seed.content(), seed.city().slug(), seed.version());
                } else if (!seed.version().equals(saved.getFirst())) {
                    removedChunks.addAll(jdbc.queryForList(
                            "SELECT id FROM knowledge_chunks WHERE document_id = ?", String.class, seed.id()));
                    jdbc.update("DELETE FROM knowledge_chunks WHERE document_id = ?", seed.id());
                    jdbc.update("""
                            UPDATE knowledge_documents
                            SET title = ?, original_file = ?, seed_version = ?, status = 'QUEUED', error = NULL,
                                lease_token = NULL, lease_until = NULL, seed_failures = 0, seed_retry_at = NULL,
                                updated_at = CURRENT_TIMESTAMP(6)
                            WHERE id = ? AND knowledge_scope = ?
                            """, title, seed.content(), seed.version(), seed.id(), seed.city().slug());
                }
            }
            publishChanges(state, removedChunks);
        });
    }

    Map<String, SeedState> citySeedStates() {
        Map<String, SeedState> statuses = new HashMap<>();
        jdbc.query("""
                SELECT knowledge_scope, seed_version, status FROM knowledge_documents
                WHERE seed_version IS NOT NULL
                """, row -> {
            statuses.put(row.getString("knowledge_scope"),
                    new SeedState(row.getString("seed_version"), row.getString("status")));
        });
        return statuses;
    }

    Optional<Job> claim(boolean allowCitySeeds) {
        String token = UUID.randomUUID().toString();
        Optional<String> claim = transaction.execute(ignored -> {
            Optional<String> next = jdbc.queryForList("""
                    SELECT id FROM knowledge_documents
                    WHERE (knowledge_scope = 'shared' OR ?) AND (
                        status = 'QUEUED' OR (status = 'PROCESSING' AND lease_until < CURRENT_TIMESTAMP(6))
                        OR (status = 'FAILED' AND seed_retry_at <= CURRENT_TIMESTAMP(6)))
                    ORDER BY (knowledge_scope <> 'shared'), created_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                    """, String.class, allowCitySeeds).stream().findFirst();
            next.ifPresent(id -> jdbc.update("""
                    UPDATE knowledge_documents
                    SET status = 'PROCESSING', lease_token = ?,
                        lease_until = CURRENT_TIMESTAMP(6) + INTERVAL 10 MINUTE, updated_at = CURRENT_TIMESTAMP(6)
                    WHERE id = ?
                    """, token, id));
            return next;
        });
        return claim.flatMap(id -> jdbc.query("""
                SELECT title, original_file, knowledge_scope FROM knowledge_documents WHERE id = ? AND lease_token = ?
                """, (row, number) -> new Job(id, token, row.getString("title"), row.getBytes("original_file"),
                row.getString("knowledge_scope")),
                id, token).stream().findFirst());
    }

    boolean renew(Job job) {
        return jdbc.update("""
                UPDATE knowledge_documents SET lease_until = CURRENT_TIMESTAMP(6) + INTERVAL 10 MINUTE
                WHERE id = ? AND lease_token = ? AND status = 'PROCESSING'
                """, job.id(), job.token()) == 1;
    }

    boolean finish(Job job, List<IndexedPart> parts) {
        return Boolean.TRUE.equals(transaction.execute(ignored -> {
            IndexState state = lockIndexState();
            int changed = jdbc.update("""
                    UPDATE knowledge_documents
                    SET status = 'READY', error = NULL, lease_token = NULL, lease_until = NULL,
                        seed_failures = 0, seed_retry_at = NULL,
                        updated_at = CURRENT_TIMESTAMP(6)
                    WHERE id = ? AND lease_token = ? AND status = 'PROCESSING'
                    """, job.id(), job.token());
            if (changed == 0) {
                return false;
            }
            List<Object[]> rows = parts.stream()
                    .map(part -> new Object[]{part.id(), job.id(), part.ordinal(), part.text().location(),
                            part.text().excerpt(), part.embedding(), part.text().sourceTitle(), part.text().sourceUrl()})
                    .toList();
            jdbc.batchUpdate("""
                    INSERT INTO knowledge_chunks
                        (id, document_id, ordinal, location, excerpt, embedding, source_title, source_url)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, rows);
            publishChanges(state, parts.stream().map(IndexedPart::id).toList());
            return true;
        }));
    }

    void fail(Job job, String reason) {
        jdbc.update("""
                UPDATE knowledge_documents
                SET status = 'FAILED', error = ?, lease_token = NULL, lease_until = NULL,
                    seed_retry_at = IF(seed_version IS NULL, NULL, TIMESTAMPADD(SECOND,
                        CASE seed_failures WHEN 0 THEN 15 WHEN 1 THEN 60 ELSE 300 END, CURRENT_TIMESTAMP(6))),
                    seed_failures = IF(seed_version IS NULL, 0, LEAST(seed_failures + 1, 3)),
                    updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = ? AND lease_token = ? AND status = 'PROCESSING'
                """, reason, job.id(), job.token());
    }

    void release(Job job) {
        jdbc.update("""
                UPDATE knowledge_documents
                SET status = 'QUEUED', lease_token = NULL, lease_until = NULL, updated_at = CURRENT_TIMESTAMP(6)
                WHERE id = ? AND lease_token = ? AND status = 'PROCESSING'
                """, job.id(), job.token());
    }

    boolean hasReadySharedChunks() {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM knowledge_chunks c JOIN knowledge_documents d ON d.id = c.document_id
                    WHERE d.status = 'READY' AND d.knowledge_scope = 'shared'
                )
                """, Boolean.class));
    }

    long readyCount() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM knowledge_chunks c
                JOIN knowledge_documents d ON d.id = c.document_id WHERE d.status = 'READY'
                """, Long.class);
    }

    List<KnowledgeService.Source> sources(String scope, String version, List<String> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(", ", Collections.nCopies(ids.size(), "?"));
        var parameters = new ArrayList<String>(ids.size() + 2);
        parameters.add(scope);
        parameters.add(version);
        parameters.addAll(ids);
        List<KnowledgeService.Source> rows = independentTransaction.execute(ignored -> jdbc.query("""
                SELECT c.id, COALESCE(c.source_title, d.title) AS title, c.excerpt, c.location, c.source_url
                FROM knowledge_chunks c
                JOIN knowledge_documents d ON d.id = c.document_id
                WHERE d.status = 'READY' AND d.knowledge_scope = ? AND d.seed_version <=> ? AND c.id IN (%s)
                """.formatted(placeholders), (row, number) -> new KnowledgeService.Source(
                row.getString("id"), row.getString("title"), row.getString("excerpt"), row.getString("location"),
                row.getString("source_url")), parameters.toArray()));
        var byId = new HashMap<String, KnowledgeService.Source>();
        rows.forEach(row -> byId.put(row.id(), row));
        return ids.stream().filter(byId::containsKey).map(byId::get).toList();
    }

    void withIndexState(Consumer<IndexState> action) {
        independentTransaction.executeWithoutResult(ignored -> action.accept(lockIndexState()));
    }

    IndexState currentIndexState() {
        return jdbc.queryForObject("SELECT epoch, revision, applied_revision FROM knowledge_index_state WHERE id = 1",
                (row, number) -> new IndexState(row.getString("epoch"), row.getLong("revision"), row.getLong("applied_revision")));
    }

    List<IndexEntry> readyVectorsAfter(String after) {
        return jdbc.query("""
                SELECT c.id, c.embedding, d.knowledge_scope FROM knowledge_chunks c
                JOIN knowledge_documents d ON d.id = c.document_id
                WHERE d.status = 'READY' AND c.id > ? ORDER BY c.id LIMIT 256
                """, this::indexEntry, after);
    }

    List<IndexEntry> indexChangesAfter(long revision, String after) {
        return jdbc.query("""
                SELECT changes.chunk_id AS id, CASE WHEN d.status = 'READY' THEN c.embedding END AS embedding,
                    d.knowledge_scope
                FROM knowledge_index_changes changes
                LEFT JOIN knowledge_chunks c ON c.id = changes.chunk_id
                LEFT JOIN knowledge_documents d ON d.id = c.document_id
                WHERE changes.revision > ? AND changes.chunk_id > ?
                ORDER BY changes.chunk_id LIMIT 256
                """, this::indexEntry, revision, after);
    }

    void markIndexApplied(long revision) {
        jdbc.update("UPDATE knowledge_index_state SET applied_revision = ? WHERE id = 1", revision);
        jdbc.update("DELETE FROM knowledge_index_changes WHERE revision <= ?", revision);
    }

    private KnowledgeService.Document document(String id) {
        return jdbc.query("SELECT " + DOCUMENT_FIELDS + " FROM knowledge_documents WHERE id = ? AND knowledge_scope = 'shared'",
                DOCUMENT_MAPPER, id)
                .stream().findFirst().orElseThrow(() -> new ApiException(404, "文档不存在。"));
    }

    private IndexState lockIndexState() {
        return jdbc.queryForObject("SELECT epoch, revision, applied_revision FROM knowledge_index_state WHERE id = 1 FOR UPDATE",
                (row, number) -> new IndexState(row.getString("epoch"), row.getLong("revision"), row.getLong("applied_revision")));
    }

    private void publishChanges(IndexState state, List<String> ids) {
        if (ids.isEmpty()) {
            return;
        }
        long revision = state.revision() + 1;
        jdbc.update("UPDATE knowledge_index_state SET revision = ? WHERE id = 1", revision);
        jdbc.batchUpdate("""
                INSERT INTO knowledge_index_changes (chunk_id, revision) VALUES (?, ?)
                ON DUPLICATE KEY UPDATE revision = ?
                """, ids.stream().map(id -> new Object[]{id, revision, revision}).toList());
    }

    private IndexEntry indexEntry(ResultSet row, int number) throws SQLException {
        return new IndexEntry(row.getString("id"), row.getBytes("embedding"), row.getString("knowledge_scope"));
    }

    record Job(String id, String token, String title, byte[] file, String scope) {}

    record IndexedPart(String id, int ordinal, DocumentText.Part text, byte[] embedding) {}

    record IndexState(String epoch, long revision, long appliedRevision) {}

    record IndexEntry(String id, byte[] embedding, String scope) {}

    record SeedState(String version, String status) {}
}
