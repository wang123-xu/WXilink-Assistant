package dev.wxassistant.chat;

import com.fasterxml.jackson.annotation.JsonInclude;
import dev.wxassistant.knowledge.KnowledgeService.Source;

import java.time.Instant;
import java.util.List;

public final class ConversationTypes {
    private ConversationTypes() {}

    public enum Mode {
        TRAVEL("旅行规划"), KNOWLEDGE("知识库问答"), CHAT("普通聊天"), CITY("城市知识库"), CITY_GUIDE("AI 城市指南");

        final String title;

        Mode(String title) {
            this.title = title;
        }
    }

    public record Summary(String id, String title, Mode mode, Instant updatedAt,
                          @JsonInclude(JsonInclude.Include.NON_NULL) String citySlug,
                          @JsonInclude(JsonInclude.Include.NON_NULL) String cityName) {}

    public record Detail(String id, String title, Mode mode, List<Message> messages,
                         @JsonInclude(JsonInclude.Include.NON_NULL) String citySlug,
                          @JsonInclude(JsonInclude.Include.NON_NULL) String cityName) {}

    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public record Message(String id, String role, String content, List<Source> citations, Plan plan, TravelUi travel) {
        public Message(String id, String role, String content, List<Source> citations, Plan plan) {
            this(id, role, content, citations, plan, null);
        }
    }

    public record TravelUi(String phase, List<String> options) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Plan(String destination, String summary, List<Day> days,
                       List<Budget> budget, double totalEstimatedCny, BudgetContext budgetContext, String railSummary) {
        public Plan(String destination, String summary, List<Day> days, List<Budget> budget, double totalEstimatedCny) {
            this(destination, summary, days, budget, totalEstimatedCny, null, null);
        }

        public Plan withRailSummary(String selectedRail) {
            return new Plan(destination, summary, days, budget, totalEstimatedCny, budgetContext, selectedRail);
        }
    }

    public record BudgetContext(Long amountCents, int people, boolean perPerson, boolean hardCap, String choice,
                                Long railCents, Long remainingCents, long deficitCents) {}

    public record Day(int day, String title, List<String> activities) {}

    public record Budget(String item, double estimatedCny) {}

    public record Turn(String content, String requestId, String replyTo) {
        public Turn(String content, String requestId) { this(content, requestId, null); }
    }

    public record Create(Mode mode, String title, String citySlug, String cityName) {}
}
