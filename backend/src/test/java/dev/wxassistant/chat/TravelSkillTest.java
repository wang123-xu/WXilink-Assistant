package dev.wxassistant.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.wxassistant.ApiException;
import dev.wxassistant.knowledge.KnowledgeService.Source;
import dev.wxassistant.knowledge.ModelGateway;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TravelSkillTest {
    private final ModelGateway model = mock(ModelGateway.class);
    private final TravelSkill skill = new TravelSkill(new ObjectMapper(), model);

    @Test
    void asksForRequiredFieldsAndConfirmsAgainAfterCorrection() {
        var destination = skill.handle(TravelSkill.Draft.empty(), "我想去杭州", List.of());
        assertThat(destination.draft().destination()).isEqualTo("杭州");
        assertThat(destination.content()).contains("玩几天");
        var days = skill.handle(destination.draft(), "三天", List.of());
        assertThat(days.draft().days()).isEqualTo(3);
        assertThat(days.content()).contains("请确认", "杭州", "3 天");
        var corrected = skill.handle(days.draft(), "改成两天", List.of());
        assertThat(corrected.content()).contains("请确认", "2 天");
        assertThat(corrected.plan()).isNull();
        verifyNoInteractions(model);

        when(model.complete(startsWith("你是旅行规划助手"), anyList(), anyString())).thenReturn("""
                {"destination":"杭州","summary":"按每人估算，费用随预订而变。","days":[
                {"day":1,"title":"西湖","activities":["步行游览西湖"]},
                {"day":2,"title":"运河","activities":["沿运河散步"]}],
                "budget":[{"item":"交通","estimatedCny":120},{"item":"住宿","estimatedCny":220}],
                "totalEstimatedCny":100,"sourceNumbers":[1,9,1]}
                """);
        var source = new Source("doc-1", "杭州短途旅行", "杭州西湖步行路线", "第 1 段");
        var result = skill.handle(corrected.draft(), "确认", List.of(source));
        assertThat(result.draft().phase()).isEqualTo(TravelSkill.Phase.COMPLETE);
        assertThat(result.plan().days()).hasSize(2);
        assertThat(result.plan().totalEstimatedCny()).isEqualTo(340);
        assertThat(result.citations()).containsExactly(source);
        var cancelled = skill.handle(result.draft(), "/取消", List.of());
        assertThat(cancelled.draft()).isEqualTo(TravelSkill.Draft.empty());
    }

    @Test
    void rejectsMalformedPlansAndRetainsConfirmationState() {
        var pending = skill.handle(TravelSkill.Draft.empty(), "去苏州一天", List.of()).draft();
        assertThat(pending.destination()).isEqualTo("苏州");
        assertThat(skill.isConfirming(pending, "确认")).isTrue();
        when(model.complete(startsWith("你是旅行规划助手"), anyList(), anyString())).thenReturn("""
                {"destination":"苏州","summary":"一日游","days":[{"day":1,"title":"园林","activities":["园林参观"]}],
                "budget":[{"item":"门票"}],"totalEstimatedCny":20}
                """);
        assertThatThrownBy(() -> skill.handle(pending, "确认", List.of()))
                .isInstanceOf(ApiException.class).hasMessageContaining("行程结构校验失败");
        assertThat(skill.isConfirming(pending, "确认")).isTrue();
    }

    @Test
    void invalidCorrectionRequiresDaysAgainBeforeConfirmation() {
        var pending = skill.handle(TravelSkill.Draft.empty(), "去苏州一天", List.of()).draft();
        var correction = skill.handle(pending, "改成31天", List.of());
        assertThat(correction.draft().phase()).isEqualTo(TravelSkill.Phase.COLLECTING);
        assertThat(correction.draft().days()).isNull();
        assertThat(skill.handle(correction.draft(), "确认", List.of()).content()).contains("玩几天");
        verifyNoInteractions(model);
    }
}
