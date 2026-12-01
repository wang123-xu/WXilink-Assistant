package dev.wxassistant.knowledge;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.wxassistant.ApiException;
import dev.wxassistant.knowledge.CityGuideSkill.Location;
import dev.wxassistant.knowledge.ModelGateway.Message;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class CityGuideSkillTest {
    private final ModelGateway model = mock(ModelGateway.class);
    private final CityGuideSkill skill = new CityGuideSkill(model, new ObjectMapper());

    @Test
    void resolvesAnUnlistedCityThenUsesItsCoordinatesAndRecentHistory() {
        when(model.complete(startsWith("你是地理编码助手"), eq(List.of()), eq("福建泉州"), eq(Duration.ofSeconds(20))))
                .thenReturn("""
                        {"status":"RESOLVED","name":"福建省泉州市","latitude":24.87,"longitude":118.67}
                        """);
        when(model.complete(contains("城市：福建省泉州市\n纬度：24.87\n经度：118.67"),
                eq(List.of()), eq("有什么美食？"), any(Duration.class))).thenReturn("可以试试面线糊。");
        var first = skill.queryCityGuide("福建泉州", null, List.of(), "有什么美食？");
        assertThat(first.location()).isEqualTo(new Location("福建省泉州市", 24.87, 118.67));

        var history = List.of(new Message("user", "有什么美食？"), new Message("assistant", first.content()));
        when(model.complete(contains("经度：118.67"), eq(history), eq("早餐呢？"), any(Duration.class)))
                .thenReturn("早餐也可以试试面线糊。");
        assertThat(skill.queryCityGuide("福建泉州", first.location(), history, "早餐呢？").content())
                .isEqualTo("早餐也可以试试面线糊。");
        verify(model, times(1)).complete(startsWith("你是地理编码助手"), anyList(), anyString(), any(Duration.class));
        verify(model).complete(startsWith("你是 AI 城市指南"), eq(history), eq("早餐呢？"),
                argThat(duration -> !duration.isNegative() && duration.compareTo(Duration.ofSeconds(100)) <= 0));
    }

    @Test
    void distinguishesAmbiguousAndUnknownNamesWithoutGeneratingAGuide() {
        when(model.complete(startsWith("你是地理编码助手"), anyList(), anyString(), any(Duration.class)))
                .thenReturn("{\"status\":\"AMBIGUOUS\"}", "{\"status\":\"NOT_FOUND\"}");
        assertThatThrownBy(() -> skill.queryCityGuide("朝阳", null, List.of(), "景点？"))
                .isInstanceOf(ApiException.class).hasMessageContaining("补充省份或区县");
        assertThatThrownBy(() -> skill.queryCityGuide("未知城", null, List.of(), "景点？"))
                .isInstanceOf(ApiException.class).hasMessageContaining("未识别");
        verify(model, never()).complete(startsWith("你是 AI 城市指南"), anyList(), anyString(), any(Duration.class));
    }

    @Test
    void rejectsZeroOutOfRangeAndNonNumericCoordinates() {
        when(model.complete(startsWith("你是地理编码助手"), anyList(), anyString(), any(Duration.class)))
                .thenReturn("""
                        {"status":"RESOLVED","name":"泉州","latitude":0,"longitude":0}
                        """, """
                        {"status":"RESOLVED","name":"泉州","latitude":90,"longitude":120}
                        """, """
                        {"status":"RESOLVED","name":"泉州","latitude":"24","longitude":120}
                        """);
        for (int attempt = 0; attempt < 3; attempt++) {
            assertThatThrownBy(() -> skill.queryCityGuide("泉州", null, List.of(), "景点？"))
                    .isInstanceOf(ApiException.class).hasMessageContaining("可用的地理坐标");
        }
        verify(model, never()).complete(startsWith("你是 AI 城市指南"), anyList(), anyString(), any(Duration.class));
    }

    @Test
    void propagatesModelTimeoutAndAllowsRetryWithKnownCoordinates() {
        var location = new Location("泉州", 24.87, 118.67);
        when(model.complete(startsWith("你是 AI 城市指南"), anyList(), eq("景点？"), any(Duration.class)))
                .thenThrow(new ApiException(504, "百炼模型响应超时，请重试。")).thenReturn("可以考虑开元寺。");
        assertThatThrownBy(() -> skill.queryCityGuide("泉州", location, List.of(), "景点？"))
                .isInstanceOf(ApiException.class).hasMessageContaining("响应超时");
        assertThat(skill.queryCityGuide("泉州", location, List.of(), "景点？").content()).contains("开元寺");
    }

    @Test
    void normalizesCityNameAndRejectsEmptyOrQuestionInput() {
        assertThat(CityGuideSkill.normalizeCityName("　福建泉州 ")).isEqualTo("福建泉州");
        for (String bad : List.of("", "？", "111", "泉州有什么好吃的？", "甲".repeat(61))) {
            assertThatThrownBy(() -> CityGuideSkill.normalizeCityName(bad)).isInstanceOf(ApiException.class);
        }
    }
}
