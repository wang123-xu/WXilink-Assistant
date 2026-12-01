package dev.wxassistant.chat;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class KnowledgeFollowUpTest {
    @Test
    void expandsReferencesAndLeavesStandaloneTopicsIndependent() {
        assertThat(ConversationService.isFollowUp("它的有效期是多久？")).isTrue();
        assertThat(ConversationService.isFollowUp(" 那怎么申请？ ")).isTrue();
        assertThat(ConversationService.isFollowUp("还有吗？")).isTrue();
        assertThat(ConversationService.isFollowUp("Can it be renewed?")).isTrue();
        assertThat(ConversationService.isFollowUp("珠穆朗玛峰有多高？")).isFalse();
        assertThat(ConversationService.isFollowUp("这个世界有几个大洲？")).isFalse();
        assertThat(ConversationService.isFollowUp("怎么申请本地旅游签证？")).isFalse();
    }
}
