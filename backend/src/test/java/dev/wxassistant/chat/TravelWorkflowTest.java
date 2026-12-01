package dev.wxassistant.chat;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.wxassistant.ApiException;
import dev.wxassistant.chat.ConversationTypes.Plan;
import dev.wxassistant.knowledge.ModelGateway;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TravelWorkflowTest {
    private final ObjectMapper json = new ObjectMapper();
    private final ModelGateway model = mock(ModelGateway.class);
    private final RailGateway gateway = mock(RailGateway.class);
    private final RailPlanner planner = new RailPlanner(gateway);
    private final TravelSkill skill = new TravelSkill(json, model, planner);
    private final String date = LocalDate.now().plusDays(2).toString();
    private final String back = LocalDate.now().plusDays(4).toString();

    @Test
    void correctionPreferenceAndBareDayDoNotInventCityOrBudget() {
        var first = skill.handle(TravelSkill.Draft.empty(), "想看博物馆", List.of());
        assertThat(first.draft().destination()).isNull();
        assertThat(first.draft().preference()).isEqualTo("博物馆");
        var tianjin = skill.handle(first.draft(), "天津", List.of());
        assertThat(tianjin.draft().destination()).isEqualTo("天津");
        var city = skill.handle(first.draft(), "北京", List.of());
        assertThat(city.draft().destination()).isEqualTo("北京");
        var corrected = skill.handle(city.draft(), "不去北京，改去成都三天", List.of());
        assertThat(corrected.draft().destination()).isEqualTo("成都");
        assertThat(corrected.draft().days()).isEqualTo(3);
        assertThat(corrected.draft().extras().spec).isNull();
        assertThat(skill.handle(city.draft(), "3", List.of()).draft().extras().spec).isNull();
    }

    @Test
    void groupCapScopeCanBeClarifiedAndSurvivesJsonReload() throws Exception {
        var group = skill.handle(TravelSkill.Draft.empty(), "两个人从武汉去成都三天，全程最多3000元", List.of());
        assertThat(group.draft().origin()).isEqualTo("武汉");
        assertThat(group.draft().phase()).isEqualTo(TravelSkill.Phase.AWAITING_CONFIRMATION);
        assertThat(group.draft().extras().spec.groupCents()).isEqualTo(300000);
        var ambiguous = skill.handle(TravelSkill.Draft.empty(), "2人去成都三天，预算上限3000元", List.of());
        assertThat(ambiguous.draft().phase()).isEqualTo(TravelSkill.Phase.SCOPE);
        var restored = json.readValue(json.writeValueAsString(ambiguous.draft()), TravelSkill.Draft.class);
        var perHead = skill.handle(restored, "2", List.of());
        assertThat(perHead.draft().extras().spec.groupCents()).isEqualTo(600000);
        var options = skill.handle(perHead.draft(), "确认", List.of());
        assertThat(options.ui().options()).hasSize(2);
        assertThat(skill.handle(options.draft(), "99", List.of()).draft().days()).isEqualTo(3);
        var old = json.readValue("{\"destination\":\"北京\",\"days\":3,\"phase\":\"AWAITING_CONFIRMATION\",\"budget\":\"3000元\"}",TravelSkill.Draft.class);
        assertThat(skill.handle(old,"确认",List.of()).ui().phase()).isEqualTo("CHOOSING_BUDGET");
    }

    @Test
    void roundTripHonorsAvailabilityAndTotalsAllTravelersOnce() throws Exception {
        railwayFixtures();
        var outbound = planner.handle(null,"往返","北京南","天津",date,back,2);
        assertThat(outbound.options()).anyMatch(s->s.startsWith("C1")).noneMatch(s->s.startsWith("D9"));
        var seats = rail(outbound,"C1");
        assertThat(seats.options()).noneMatch(s->s.startsWith("一等座"));
        var returning = rail(seats,"二等座");
        var restored = json.readValue(json.writeValueAsString(returning.state()), RailPlanner.State.class);
        var reverseSeats = planner.handle(restored,"C2",null,null,null,null,2);
        var result = rail(reverseSeats,"二等座");
        assertThat(result.totalCents()).isEqualTo(2*(5450+5550));
        assertThat(RailPlanner.summary(result.state())).contains("C1","C2","返程","查询于","220.00");
        assertThat(rail(result,"二等座").totalCents()).isEqualTo(result.totalCents());
    }

    @Test
    void missingPriceCanBeRetriedOrEnteredAndTimeoutCanBeSkipped() {
        railwayFixtures();
        when(gateway.prices(any(),eq(date))).thenReturn(Map.of());
        var selected = rail(rail(planner.handle(null,"单程","北京南","天津",date,null,2),"C1"),"二等座");
        assertThat(selected.totalCents()).isNull();
        assertThat(rail(selected,"重新查询").options()).contains("手动填写单人单程票价");
        var manual = rail(rail(selected,"手动"),"54.50");
        assertThat(manual.totalCents()).isEqualTo(10900);
        assertThat(manual.text()).contains("用户填报");
        assertThat(rail(selected,"待核实").totalCents()).isNull();
        when(gateway.trains("北京南","天津",date)).thenThrow(new RailGateway.Unavailable(true));
        var timeout = planner.handle(null,"单程","北京南","天津",date,null,2);
        assertThat(timeout.options()).contains("重新查询");
        assertThat(rail(timeout,"跳过").done()).isTrue();
        assertThat(rail(timeout,"跳过").totalCents()).isNull();
    }

    @Test
    void chosenBudgetIsAuthoritativeAndDayPatchIsLocal() {
        var cap = new TripBudget.Spec(300000,2,false,true);
        var choice = TripBudget.choices(cap,3,10900).getFirst();
        assertThat(choice.availableAfterRailCents()).isEqualTo(289100);
        assertThat(TripBudget.choices(new TripBudget.Spec(1000,2,false,true),3,10900))
                .allMatch(TripBudget.Choice::blocked);
        var itinerary = new TripItineraries(json,model);
        when(model.complete(startsWith("你是旅行规划助手"),anyList(),anyString())).thenReturn("""
                {"summary":"三天","days":[{"day":1,"title":"一","activities":["上午：散步"]},
                 {"day":2,"title":"二","activities":["上午：散步","下午：博物馆"]},
                 {"day":3,"title":"三","activities":["上午：返程"]}],"budget":[]}
                """);
        var original = itinerary.generate("天津",3,"测试",List.of(),cap,choice,10900L,2).plan().withRailSummary("C1 二等座");
        assertThat(original.budget()).isEqualTo(choice.budget());
        when(model.complete(startsWith("你是行程局部修改助手"),anyList(),anyString())).thenReturn("""
                {"day":2,"slot":1,"activity":"下午：公园","costChanges":[{"item":"景点门票","deltaCny":-5.50}]}
                ""","{}");
        Plan edited = itinerary.edit(original,"第2天下午换成公园");
        assertThat(edited.days().get(0)).isEqualTo(original.days().get(0));
        assertThat(edited.days().get(2)).isEqualTo(original.days().get(2));
        assertThat(edited.days().get(1).activities()).containsExactly("上午：散步","下午：公园");
        assertThat(edited.railSummary()).isEqualTo(original.railSummary());
        assertThat(TripBudget.cents(edited.totalEstimatedCny())).isEqualTo(choice.totalCents()-550);
        assertThatThrownBy(()->itinerary.edit(edited,"第2天下午换成逛街")).isInstanceOf(ApiException.class);
    }

    private RailPlanner.Result rail(RailPlanner.Result r,String input) {
        return planner.handle(r.state(),input,null,null,null,null,2);
    }

    private void railwayFixtures() {
        when(gateway.stations("北京南")).thenReturn(List.of(new RailGateway.Station("北京南","VNP")));
        when(gateway.stations("天津")).thenReturn(List.of(new RailGateway.Station("天津","TJP")));
        var outbound = new RailGateway.Train("C1","北京南","天津","10:00","11:00","01:00",Map.of("二等座","有","一等座","1"));
        var insufficient = new RailGateway.Train("D9","北京南","天津","12:00","13:00","01:00",Map.of("二等座","1"));
        var returning = new RailGateway.Train("C2","天津","北京南","12:00","13:00","01:00",Map.of("二等座","2"));
        when(gateway.trains("北京南","天津",date)).thenReturn(List.of(outbound,insufficient));
        when(gateway.trains("天津","北京南",back)).thenReturn(List.of(returning));
        when(gateway.prices(outbound,date)).thenReturn(Map.of("二等座",5450L));
        when(gateway.prices(returning,back)).thenReturn(Map.of("二等座",5550L));
    }
}
