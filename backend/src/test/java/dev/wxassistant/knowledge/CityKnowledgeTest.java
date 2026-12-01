package dev.wxassistant.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.wxassistant.ApiException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static dev.wxassistant.knowledge.KnowledgeService.CityStatus.FAILED;
import static dev.wxassistant.knowledge.KnowledgeService.CityStatus.PENDING;
import static dev.wxassistant.knowledge.KnowledgeService.CityStatus.READY;
import static dev.wxassistant.knowledge.KnowledgeService.CityStatus.UNCONFIGURED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CityKnowledgeTest {
    private final CityCatalog catalog = new CityCatalog(new ObjectMapper());

    @Test
    void catalogIncludesEveryCityWithStableSeedIdsAndSourceMetadata() {
        var reloaded = new CityCatalog(new ObjectMapper());
        assertThat(catalog.seeds()).extracting(seed -> seed.city().slug())
                .containsExactly("beijing", "shanghai", "nanjing", "chengdu", "wuhan", "tianjin", "shenzhen");
        for (var seed : catalog.seeds()) {
            assertThat(seed.id()).isEqualTo(reloaded.seed(seed.city().slug()).id());
            assertThat(seed.version()).isEqualTo(reloaded.seed(seed.city().slug()).version());
            assertThat(seed.city().sections()).extracting(CityCatalog.Section::topic)
                    .containsExactly("文化历史", "著名景点", "特色美食", "文化习俗", "游玩注意事项");
            assertThat(catalog.parts(seed.content())).allSatisfy(part -> {
                assertThat(part.sourceTitle()).isNotBlank();
                assertThat(part.sourceUrl()).startsWith("http");
                assertThat(part.location()).contains("核实于");
            });
        }
    }

    @Test
    void keepsTheCatalogBrowsableWithoutCredentialsOrRedis() {
        var store = mock(KnowledgeStore.class);
        var index = mock(RedisKnowledgeIndex.class);
        var model = mock(ModelGateway.class);
        var knowledge = new KnowledgeService(store, index, model, catalog);
        var cities = new CityController(catalog, knowledge, new CityGuideSkill(model, new ObjectMapper()));

        assertThat(cities.list()).hasSize(7).allSatisfy(city -> assertThat(city.knowledgeStatus()).isEqualTo(UNCONFIGURED));
        assertThat(cities.get("beijing").sections()).hasSize(5);
        assertThat(cities.guideStatus().status()).isEqualTo(CityGuideSkill.Status.UNCONFIGURED);
        assertThatThrownBy(() -> knowledge.searchCity("beijing", "有哪些景点？"))
                .isInstanceOf(ApiException.class).hasMessageContaining("尚未配置");
        assertThatThrownBy(() -> cities.get("shared")).isInstanceOf(ApiException.class).hasMessageContaining("暂未收录");
        verifyNoInteractions(store, index);
    }

    @Test
    void reportsCurrentSeedAndIndexStateIndependently() {
        var store = mock(KnowledgeStore.class);
        var index = mock(RedisKnowledgeIndex.class);
        var model = mock(ModelGateway.class);
        var knowledge = new KnowledgeService(store, index, model, catalog);
        when(model.configured()).thenReturn(true);
        when(store.citySeedStates()).thenReturn(Map.of(
                "beijing", new KnowledgeStore.SeedState(catalog.seed("beijing").version(), "READY"),
                "shanghai", new KnowledgeStore.SeedState(catalog.seed("shanghai").version(), "FAILED"),
                "nanjing", new KnowledgeStore.SeedState("older-version", "READY")));
        when(index.isCurrent()).thenReturn(false, true);

        assertThat(knowledge.cityStatuses()).containsEntry("beijing", PENDING)
                .containsEntry("shanghai", FAILED).containsEntry("nanjing", PENDING);
        assertThat(knowledge.cityStatuses()).containsEntry("beijing", READY)
                .containsEntry("shanghai", FAILED).containsEntry("nanjing", PENDING);
    }

    @Test
    void appliesTheConversationScopeAtBothRetrievalSteps() {
        var store = mock(KnowledgeStore.class);
        var index = mock(RedisKnowledgeIndex.class);
        var model = mock(ModelGateway.class);
        var knowledge = new KnowledgeService(store, index, model, catalog);
        var seed = catalog.seed("beijing");
        var vector = new byte[ModelGateway.DIMENSIONS * Float.BYTES];
        var hits = List.of("city-chunk", "unexpected-other-scope-chunk");
        var citySource = new KnowledgeService.Source("city-chunk", "来源", "北京景点介绍", "景点", "https://example.com");
        when(model.configured()).thenReturn(true);
        when(store.citySeedStates()).thenReturn(Map.of("beijing", new KnowledgeStore.SeedState(seed.version(), "READY")));
        when(store.hasReadySharedChunks()).thenReturn(true);
        when(model.embed(List.of("北京\n有哪些景点？"))).thenReturn(List.of(vector));
        when(model.embed(List.of("有哪些景点？"))).thenReturn(List.of(vector));
        when(index.search("beijing", vector)).thenReturn(hits);
        when(index.search("shared", vector)).thenReturn(hits);
        when(store.sources("beijing", seed.version(), hits)).thenReturn(List.of(citySource));

        assertThat(knowledge.searchCity("beijing", "有哪些景点？")).containsExactly(citySource);
        assertThat(knowledge.search("有哪些景点？")).isEmpty();
        verify(store).sources("shared", null, hits);
        assertThat(RedisKnowledgeIndex.scopedQuery("beijing")).startsWith("(@knowledge_scope:{beijing})=>[KNN 5 ");
        assertThatThrownBy(() -> RedisKnowledgeIndex.scopedQuery("beijing|shared")).isInstanceOf(IllegalArgumentException.class);
    }
}
