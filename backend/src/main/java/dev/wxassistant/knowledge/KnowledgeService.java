package dev.wxassistant.knowledge;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.wxassistant.ApiException;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class KnowledgeService {
    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeService.class);
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final int MAX_TITLE_LENGTH = 240;
    private static final int MAX_QUERY_LENGTH = 4_000;
    private static final Duration INDEX_REFRESH_INTERVAL = Duration.ofSeconds(15);

    private final KnowledgeStore store;
    private final RedisKnowledgeIndex index;
    private final ModelGateway model;
    private final CityCatalog catalog;
    private final AtomicBoolean workerBusy = new AtomicBoolean();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("knowledge-import").factory());
    private Instant lastRefresh = Instant.EPOCH;
    private boolean indexWasAvailable = true;
    private boolean seedsSynchronized;

    KnowledgeService(KnowledgeStore store, RedisKnowledgeIndex index, ModelGateway model, CityCatalog catalog) {
        this.store = store;
        this.index = index;
        this.model = model;
        this.catalog = catalog;
    }

    public List<Source> search(String query) {
        if (query == null || query.isBlank() || !store.hasReadySharedChunks()) {
            return List.of();
        }
        return search(query, KnowledgeStore.SHARED, null);
    }

    public List<Source> searchCity(String citySlug, String query) {
        CityCatalog.Seed seed = catalog.seed(citySlug);
        CityStatus problem = configurationProblem();
        CityStatus status = problem == null ? seedStatus(seed, store.citySeedStates()) : problem;
        switch (status) {
            case UNCONFIGURED -> throw new ApiException(503, "城市知识库尚未配置模型，仍可浏览城市资料。");
            case PENDING -> throw new ApiException(503, "这座城市的资料正在建立索引，请稍后重试。");
            case FAILED -> throw new ApiException(503, "这座城市的知识库暂时不可用，请稍后重试。");
            case READY -> { }
        }
        return search(seed.city().name() + "\n" + query, citySlug, seed.version());
    }

    Map<String, CityStatus> cityStatuses() {
        var statuses = new HashMap<String, CityStatus>();
        CityStatus problem = configurationProblem();
        if (problem != null) {
            catalog.seeds().forEach(seed -> statuses.put(seed.city().slug(), problem));
            return statuses;
        }
        var seedStates = store.citySeedStates();
        for (var seed : catalog.seeds()) {
            statuses.put(seed.city().slug(), seedStatus(seed, seedStates));
        }
        if (statuses.containsValue(CityStatus.READY) && !index.isCurrent()) {
            statuses.replaceAll((slug, status) -> status == CityStatus.READY ? CityStatus.PENDING : status);
        }
        return statuses;
    }

    private CityStatus configurationProblem() {
        try {
            return model.configured() ? null : CityStatus.UNCONFIGURED;
        } catch (ApiException unavailable) {
            return CityStatus.FAILED;
        }
    }

    private static CityStatus seedStatus(CityCatalog.Seed seed, Map<String, KnowledgeStore.SeedState> seedStates) {
        var state = seedStates.get(seed.city().slug());
        if (state == null || !seed.version().equals(state.version())) {
            return CityStatus.PENDING;
        }
        return switch (state.status()) {
            case "READY" -> CityStatus.READY;
            case "FAILED" -> CityStatus.FAILED;
            default -> CityStatus.PENDING;
        };
    }

    private List<Source> search(String query, String scope, String version) {
        String text = query.strip();
        if (text.codePointCount(0, text.length()) > MAX_QUERY_LENGTH) {
            text = text.substring(0, text.offsetByCodePoints(0, MAX_QUERY_LENGTH));
        }
        byte[] embedding = model.embed(List.of(text)).getFirst();
        return store.sources(scope, version, index.search(scope, embedding));
    }

    List<Document> documents() {
        return store.documents();
    }

    Document upload(MultipartFile file) {
        String title = file.getOriginalFilename();
        if (file.isEmpty() || title == null || title.isBlank()) {
            throw new ApiException(400, "请选择包含正文的文档。");
        }
        title = title.substring(Math.max(title.lastIndexOf('/'), title.lastIndexOf('\\')) + 1).strip();
        if (title.length() > MAX_TITLE_LENGTH || title.chars().anyMatch(Character::isISOControl)) {
            throw new ApiException(400, "文件名无效或超过 240 个字符。");
        }
        if (!DocumentText.supports(title)) {
            throw new ApiException(400, "请选择 PDF、DOCX、TXT 或 Markdown 文件。");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ApiException(413, "单个文档不能超过 10 MB。");
        }
        try {
            return store.create(title, file.getBytes());
        } catch (IOException e) {
            throw new ApiException(400, "无法读取上传的文件，请重新选择。");
        }
    }

    Document retry(String id) {
        validateId(id);
        return store.retry(id);
    }

    void delete(String id) {
        validateId(id);
        store.delete(id);
    }

    @Scheduled(initialDelay = 1_000, fixedDelay = 1_000)
    void poll() {
        if (!workerBusy.compareAndSet(false, true)) {
            return;
        }
        worker.execute(() -> {
            try {
                if (!seedsSynchronized) {
                    store.syncCitySeeds(catalog.seeds());
                    seedsSynchronized = true;
                }
                if (Duration.between(lastRefresh, Instant.now()).compareTo(INDEX_REFRESH_INTERVAL) >= 0) {
                    refreshIndex();
                }
                store.claim(configurationProblem() == null).ifPresent(this::importDocument);
            } catch (RuntimeException e) {
                LOG.warn("Knowledge import worker failed ({}).", e.getClass().getSimpleName());
            } finally {
                workerBusy.set(false);
            }
        });
    }

    private void importDocument(KnowledgeStore.Job job) {
        try {
            List<DocumentText.Part> parts = KnowledgeStore.SHARED.equals(job.scope())
                    ? DocumentText.extract(job.title(), job.file()) : catalog.parts(job.file());
            List<KnowledgeStore.IndexedPart> indexed = new ArrayList<>(parts.size());
            for (int start = 0; start < parts.size(); start += ModelGateway.MAX_BATCH) {
                if (!store.renew(job)) {
                    return;
                }
                int end = Math.min(start + ModelGateway.MAX_BATCH, parts.size());
                List<byte[]> vectors = model.embed(parts.subList(start, end).stream()
                        .map(part -> job.title() + "\n" + part.excerpt()).toList());
                for (int i = start; i < end; i++) {
                    int ordinal = i + 1;
                    indexed.add(new KnowledgeStore.IndexedPart(job.id() + ":" + ordinal, ordinal, parts.get(i),
                            vectors.get(i - start)));
                }
            }
            if (store.finish(job, indexed)) {
                refreshIndex();
            }
        } catch (ApiException e) {
            if (Thread.currentThread().isInterrupted()) {
                store.release(job);
            } else {
                store.fail(job, e.getMessage());
            }
        } catch (RuntimeException e) {
            LOG.warn("Knowledge document processing failed ({}).", e.getClass().getSimpleName());
            store.fail(job, "文档处理失败，请稍后重试。");
        }
    }

    private void refreshIndex() {
        lastRefresh = Instant.now();
        try {
            index.refresh();
            if (!indexWasAvailable) {
                LOG.info("Knowledge index recovered.");
            }
            indexWasAvailable = true;
        } catch (ApiException e) {
            if (indexWasAvailable) {
                LOG.warn("Knowledge index is unavailable.");
            }
            indexWasAvailable = false;
        }
    }

    private void validateId(String id) {
        if (id.length() != 36 || !id.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}")) {
            throw new ApiException(404, "文档不存在。");
        }
    }

    @PreDestroy
    void close() {
        worker.shutdownNow();
    }

    public record Document(String id, String title, String status,
                           @JsonInclude(JsonInclude.Include.NON_NULL) String error, Instant updatedAt) {}

    enum CityStatus { READY, PENDING, FAILED, UNCONFIGURED }

    public record Source(String id, String title, String excerpt, String location,
                         @JsonInclude(JsonInclude.Include.NON_NULL) String sourceUrl) {
        public Source(String id, String title, String excerpt, String location) {
            this(id, title, excerpt, location, null);
        }
    }
}
