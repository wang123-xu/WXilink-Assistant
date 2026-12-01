package dev.wxassistant.wechat;

import com.github.wechat.ilink.sdk.core.model.MessageItem;
import com.github.wechat.ilink.sdk.core.model.WeixinMessage;
import dev.wxassistant.chat.ConversationTypes.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WechatBindingServiceTest {
    @Test
    void numbersTheCurrentOptionsInTheirOriginalOrder() {
        var prompt = new Message("a", "assistant", "请选择", null, null,
                new TravelUi("SCOPE", List.of("仅当地开销", "含已计铁路费用")));
        assertThat(WechatBindingService.formatReply(prompt))
                .isEqualTo("请选择\n\n回复编号选择\n1. 仅当地开销\n2. 含已计铁路费用");
        assertThat(WechatBindingService.formatReply(new Message("b", "assistant", "旧回复", null, null)))
                .isEqualTo("旧回复");
    }

    @Test
    void preservesRailFareGroupBudgetAndDeficitWithFractionalYuan() {
        var context = new BudgetContext(7000L, 2, true, false, null, 15300L, -1300L, 1300L);
        var plan = new Plan("杭州", "", List.of(new Day(1, "西湖", List.of("上午", "下午", "晚上"))),
                List.of(new Budget("去程火车票", 153)), 153, context, "G1 二等座 76.50 元/人");
        assertThat(WechatBindingService.formatReply(new Message("a", "assistant", "行程", null, plan)))
                .contains("76.50 元/人", "晚上", "预计总支出：153 元", "2 人合计 · 含已计铁路费用", "参考预算：140 元（每人 70 元）", "超出预算：13 元")
                .doesNotContain("预算结余", "回复编号");
        var legacyPlan = new Plan("杭州", "", List.of(), List.of(new Budget("车费", 76.5)), 76.5);
        assertThat(WechatBindingService.formatReply(new Message("b", "assistant", "", null, legacyPlan)))
                .contains("预计总支出：76.50 元", "车费 76.50 元").doesNotContain("含已计铁路费用");
    }

    @Test
    void acceptsOnlyBoundPrivateTextWithAUsableReplyContext() {
        WeixinMessage incoming = new WeixinMessage();
        incoming.setMessage_id(6L);
        incoming.setFrom_user_id("owner");
        incoming.setTo_user_id("bot");
        incoming.setMessage_type(1);
        incoming.setContext_token("context");
        incoming.setItem_list(List.of(new MessageItem(), MessageItem.text(" 去杭州  "), MessageItem.text("三天")));
        assertThat(WechatBindingService.inboundText(incoming, "owner", "bot")).isEqualTo("去杭州\n三天");
        assertThat(WechatBindingService.inboundText(incoming, "other", "bot")).isNull();
        assertThat(WechatBindingService.inboundText(incoming, "owner", "otherBot")).isNull();

        incoming.setMessage_type(2);
        assertThat(WechatBindingService.inboundText(incoming, "owner", "bot")).isNull();
        incoming.setMessage_type(1);
        incoming.setItem_list(List.of(new MessageItem()));
        assertThat(WechatBindingService.inboundText(incoming, "owner", "bot")).isNull();

        incoming.setItem_list(List.of(MessageItem.text("确认")));
        incoming.setContext_token(null);
        assertThat(WechatBindingService.inboundText(incoming, "owner", "bot")).isNull();
    }
}
