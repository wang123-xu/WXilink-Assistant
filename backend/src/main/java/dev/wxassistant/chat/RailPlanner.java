package dev.wxassistant.chat;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static dev.wxassistant.chat.RailGateway.Station;
import static dev.wxassistant.chat.RailGateway.Train;

@Component
public class RailPlanner {
    public enum Step { MODE, DATE, FROM, TO, TRAINS, SEATS, PRICE, MANUAL, EMPTY, ERROR, DONE }

    public record Route(String origin, String destination, Station from, Station to, String date,
                        String returnDate, boolean roundTrip, int people) {}
    public record Leg(boolean returning, String from, String to, String date, Train train, String seat,
                      String availability, Long unitCents, String source, String queriedAt) {}
    public record State(Route route, List<Leg> legs, Step step, Step retryStep, boolean mayRetry,
                        List<Station> stations, List<Train> trains, int page, boolean more,
                        Train train, Map<String, Long> prices, String seat, String queriedAt) {}
    public record Result(State state, String text, List<String> options, boolean done, Long totalCents) {}

    private static final String SKIP = "跳过本程铁路";
    private static final String RETRY = "重新查询";
    private static final String MANUAL = "手动填写单人单程票价";
    private static final String NO_PRICE = "保留车次，票价待核实";
    private static final String NEXT = "下一页车次";
    private static final String PREV = "上一页车次";
    private static final String OTHER = "重新选择车次";
    private static final String DATE = "更改本程日期";
    private static final String FROM = "更改本程出发站";
    private static final String TO = "更改本程到达站";
    private static final int PAGE_SIZE = 5;
    private final RailGateway gateway;

    RailPlanner(RailGateway gateway) {
        this.gateway = gateway;
    }

    public Result handle(State state, String input, String origin, String destination, String date, String returnDate, int people) {
        String answer = input == null ? "" : input.strip();
        if (state == null) {
            Route route = new Route(clean(origin), clean(destination), null, null, clean(date), clean(returnDate), false, Math.max(1, people));
            state = new State(route, List.of(), Step.MODE, null, true, List.of(), List.of(), 0, false, null, Map.of(), null, null);
        }
        Flow flow = new Flow(state);
        return flow.reply(answer);
    }

    public static Long knownCents(State state) {
        if (state == null) return null;
        long total = 0;
        boolean known = false;
        for (Leg leg : state.legs()) {
            if (leg.unitCents() != null) {
                known = true;
                total += leg.unitCents() * state.route().people();
            }
        }
        return known ? total : null;
    }

    public static String summary(State state) {
        if (state == null || state.legs().isEmpty()) return "尚未选定铁路行程。";
        List<String> rows = new ArrayList<>();
        for (Leg leg : state.legs()) {
            String prefix = (leg.returning() ? "返程 " : "去程 ") + leg.date() + " " + leg.from() + " → " + leg.to();
            String details = leg.train() == null ? "" : "，" + leg.train().code() + " " + times(leg.train())
                    + "，" + leg.seat() + "（查询时余票 " + leg.availability() + "）";
            String price = leg.unitCents() == null ? "票价待核实" : "每人 ¥" + money(leg.unitCents()) + "（" + leg.source() + "）";
            if (leg.train() == null && leg.unitCents() == null) price = "已跳过，费用未计入";
            if (leg.train() == null && leg.unitCents() != null) details += "，车次、时刻及余票待核实";
            rows.add(prefix + details + "，" + price + (leg.queriedAt() == null ? "" : " · 查询于 " + leg.queriedAt()));
        }
        Long total = knownCents(state);
        rows.add(total == null ? "铁路费用待核实。" : state.route().people() + " 人" +
                (state.legs().stream().anyMatch(leg -> leg.unitCents() == null) ? "已知铁路小计" : "铁路合计") + " ¥" + money(total));
        return String.join("\n", rows);
    }

    private static String timestamp() {
        return java.time.ZonedDateTime.now(ZoneId.of("Asia/Shanghai"))
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss XXX"));
    }

    private static String money(long cents) {
        return BigDecimal.valueOf(cents, 2).toPlainString();
    }

    private static String clean(String value) {
        return value == null ? "" : value.strip();
    }

    private static String times(Train train) {
        LocalDateTime arrival = arrival(train, LocalDate.of(2000, 1, 1));
        long offset = arrival.toLocalDate().toEpochDay() - LocalDate.of(2000, 1, 1).toEpochDay();
        return train.departure() + "–" + (offset > 0 ? "+" + offset + "天 " : "") + train.arrival();
    }

    private static LocalDateTime arrival(Train train, LocalDate date) {
        LocalDateTime departure = date.atTime(LocalTime.parse(train.departure()));
        if (train.duration() != null && train.duration().matches("[0-9]{1,3}:[0-5][0-9]")) {
            String[] parts = train.duration().split(":");
            return departure.plusHours(Long.parseLong(parts[0])).plusMinutes(Long.parseLong(parts[1]));
        }
        LocalTime clock = LocalTime.parse(train.arrival());
        return date.plusDays(clock.isBefore(departure.toLocalTime()) ? 1 : 0).atTime(clock);
    }

    private static boolean fits(String quantity, int people) {
        if ("有".equals(quantity)) return true;
        if (quantity == null || !quantity.matches("[0-9]{1,6}")) return false;
        return Integer.parseInt(quantity) >= people;
    }

    private static String seatStatus(String raw) {
        if (raw == null || raw.isBlank() || raw.equals("--") || raw.equals("*")) return "未提供";
        if (raw.matches("[0-9]+")) return raw + "张";
        return raw;
    }

    private static String trainLabel(Train train) {
        String seats = train.seats().entrySet().stream().map(e -> e.getKey() + " " + seatStatus(e.getValue()))
                .collect(java.util.stream.Collectors.joining("、"));
        return train.code() + " " + train.from() + "→" + train.to() + " " + times(train) + " · " + (seats.isEmpty() ? "余票未提供" : seats);
    }

    private class Flow {
        private String origin, destination, date, returnDate;
        private Station from, to;
        private boolean roundTrip;
        private final int people;
        private final List<Leg> legs;
        private Step step, retryStep;
        private boolean mayRetry;
        private List<Station> stations;
        private List<Train> trains;
        private int page;
        private boolean more;
        private Train train;
        private Map<String, Long> prices;
        private String seat, queriedAt;
        private String hint = "";

        Flow(State s) {
            Route r = s.route();
            origin = r.origin(); destination = r.destination(); from = r.from(); to = r.to();
            date = r.date(); returnDate = r.returnDate(); roundTrip = r.roundTrip(); people = r.people();
            legs = new ArrayList<>(s.legs()); step = s.step(); retryStep = s.retryStep(); mayRetry = s.mayRetry();
            stations = s.stations(); trains = s.trains(); page = s.page(); more = s.more();
            train = s.train(); prices = s.prices(); seat = s.seat(); queriedAt = s.queriedAt();
        }

        boolean returning() { return !legs.isEmpty() && roundTrip; }
        String travelDate() { return returning() ? returnDate : date; }
        String direction() { return returning() ? "返程" : "去程"; }
        String name(boolean start) {
            Station selected = start ? from : to;
            return selected == null ? (start ? origin : destination) : selected.name();
        }
        State state() {
            return new State(new Route(origin, destination, from, to, date, returnDate, roundTrip, people),
                    List.copyOf(legs), step, retryStep, mayRetry, stations, trains, page, more, train, prices, seat, queriedAt);
        }

        Result reply(String answer) {
            List<String> original = options();
            String choice = answer;
            if (step != Step.MANUAL && answer.matches("[1-9][0-9]?")) {
                int index = Integer.parseInt(answer) - 1;
                if (index < original.size()) choice = original.get(index);
            }
            try {
                if (step != Step.DONE) accept(choice);
            } catch (RailGateway.Unavailable unavailable) {
                retryStep = step;
                mayRetry = unavailable.mayRetry;
                step = Step.ERROR;
            }
            State s = state();
            boolean done = step == Step.DONE;
            Long total = done && legs.stream().allMatch(leg -> leg.unitCents() != null) ? knownCents(s) : null;
            return new Result(s, hint + prompt(s), options(), done, total);
        }

        void accept(String choice) {
            if (choice.equals(SKIP) || choice.equals("跳过") || choice.equals("跳过铁路")) {
                finish(null, null, "跳过");
                return;
            }
            if (choice.equals(DATE) && options().contains(DATE)) { step = Step.DATE; return; }
            if ((choice.equals(FROM) || choice.equals(TO)) && options().contains(choice)) {
                step = choice.equals(FROM) ? Step.FROM : Step.TO;
                stations = List.of();
                return;
            }
            switch (step) {
                case MODE -> {
                    if (choice.matches(".*(?:单程|只查去程|仅去程).*") || choice.equals("去程")) roundTrip = false;
                    else if (choice.matches(".*(?:往返|来回|去返|返程).*")) roundTrip = true;
                    else return;
                    advance();
                }
                case DATE -> {
                    if (!dateValid(choice)) { hint = "请填写有效的出行日期。\n"; return; }
                    if (returning()) returnDate = choice; else date = choice;
                    advance();
                }
                case FROM, TO -> {
                    boolean start = step == Step.FROM;
                    for (Station station : stations) {
                        if (choice.equals(stationLabel(station)) || choice.equals(station.name()) || choice.equalsIgnoreCase(station.code())) {
                            setStation(start, station); advance(); return;
                        }
                    }
                    if (!choice.isBlank() && choice.length() <= 20 && !choice.matches("\\d+")) resolve(start, choice);
                }
                case TRAINS -> {
                    if (choice.equals(NEXT) && more) { load(page + 1); return; }
                    if (choice.equals(PREV) && page > 0) { load(page - 1); return; }
                    for (Train candidate : trains) {
                        if (choice.equals(trainLabel(candidate)) || choice.equalsIgnoreCase(candidate.code())) {
                            train = candidate; seat = null; prices = Map.of(); loadPrices(); return;
                        }
                    }
                }
                case SEATS -> {
                    if (choice.equals(OTHER)) { load(page); return; }
                    for (var entry : train.seats().entrySet()) {
                        if (fits(entry.getValue(), people) && (choice.equals(entry.getKey()) || choice.equals(seatLabel(entry.getKey())))) {
                            seat = entry.getKey();
                            Long amount = prices.get(seat);
                            if (amount != null) finish(train, amount, "12306 查询价"); else step = Step.PRICE;
                            return;
                        }
                    }
                }
                case PRICE -> {
                    if (choice.equals(MANUAL) || choice.equals("手动")) step = Step.MANUAL;
                    else if (choice.equals(NO_PRICE) || choice.equals("待核实")) finish(train, null, "未取到价格");
                    else if (choice.equals(RETRY) && mayRetry) {
                        loadPrices();
                        Long amount = prices.get(seat);
                        if (amount != null) finish(train, amount, "12306 查询价"); else step = Step.PRICE;
                    }
                }
                case MANUAL -> {
                    Long amount = RailGateway.cents(choice.replaceFirst("^[¥￥]\\s*", "").replaceFirst("\\s*元$", ""));
                    if (choice.equals(NO_PRICE) && train != null) finish(train, null, "未取到价格");
                    else if (amount == null) hint = "请输入大于零、最多两位小数的人民币金额。\n";
                    else finish(train, amount, "用户填报");
                }
                case EMPTY -> { /* Date and station changes are handled above. */ }
                case ERROR -> {
                    if (choice.equals(MANUAL)) { train = null; seat = null; step = Step.MANUAL; }
                    else if (choice.equals(RETRY) && mayRetry) {
                        switch (retryStep) {
                            case FROM -> resolve(true, origin);
                            case TO -> resolve(false, destination);
                            default -> load(page);
                        }
                    }
                }
                case DONE -> { }
            }
        }

        void advance() {
            if (!dateValid(travelDate())) { step = Step.DATE; return; }
            if (from == null) { resolve(true, origin); return; }
            if (to == null) { resolve(false, destination); return; }
            load(0);
        }

        boolean dateValid(String raw) {
            try {
                LocalDate parsed = LocalDate.parse(raw);
                return !parsed.isBefore(LocalDate.now(ZoneId.of("Asia/Shanghai"))) &&
                        (!returning() || !parsed.isBefore(LocalDate.parse(date)));
            } catch (DateTimeParseException invalid) { return false; }
        }

        String stationLabel(Station station) { return station.name() + "站（" + station.code() + "）"; }

        void resolve(boolean start, String query) {
            step = start ? Step.FROM : Step.TO;
            setStation(start, null);
            if (start) origin = query; else destination = query;
            stations = List.of();
            if (query.isBlank()) return;
            String key = query.replaceFirst("(?:火车站|站|市)$", "");
            stations = gateway.stations(key.isBlank() ? query : key);
            for (Station candidate : stations) {
                if (candidate.code().equalsIgnoreCase(query) || (query.endsWith("站") && candidate.name().equals(key))) {
                    setStation(start, candidate); advance(); return;
                }
            }
            if (stations.size() == 1) { setStation(start, stations.getFirst()); advance(); }
            else if (stations.isEmpty()) hint = "未找到匹配车站，可重新输入站名或三字码。\n";
        }

        void setStation(boolean start, Station station) {
            if (start) from = station; else to = station;
            stations = List.of();
        }

        void load(int requestedPage) {
            step = Step.TRAINS;
            page = requestedPage;
            train = null; prices = Map.of(); seat = null;
            List<Train> all = gateway.trains(name(true), name(false), travelDate());
            queriedAt = timestamp();
            List<Train> usable = all.stream().filter(this::afterOutward)
                    .filter(t -> t.seats().values().stream().anyMatch(q -> fits(q, people))).toList();
            if (usable.isEmpty()) {
                step = Step.EMPTY;
                hint = all.isEmpty() ? "12306 未返回该日期、这两个车站之间的直达车次。\n"
                        : "没有可确认满足当前人数及出行时间的车次，余票未知的席别未列为可选。\n";
                trains = List.of(); more = false; return;
            }
            page = Math.min(requestedPage, (usable.size() - 1) / PAGE_SIZE);
            int first = page * PAGE_SIZE;
            trains = List.copyOf(usable.subList(first, Math.min(first + PAGE_SIZE, usable.size())));
            more = first + trains.size() < usable.size();
        }

        boolean afterOutward(Train candidate) {
            if (!returning()) return true;
            Leg outward = legs.getFirst();
            if (outward.train() == null) return true;
            LocalDateTime earliest = arrival(outward.train(), LocalDate.parse(outward.date()));
            return !LocalDate.parse(returnDate).atTime(LocalTime.parse(candidate.departure())).isBefore(earliest);
        }

        void loadPrices() {
            step = Step.SEATS;
            try {
                prices = gateway.prices(train, travelDate());
                queriedAt = timestamp();
                mayRetry = true;
            } catch (RailGateway.Unavailable problem) {
                mayRetry = problem.mayRetry;
                hint = problem.getMessage() + "，已保留车次与余票，票价待核实。\n";
            }
        }

        void finish(Train selected, Long amount, String source) {
            boolean back = returning();
            legs.add(new Leg(back, name(true), name(false), travelDate(), selected, selected == null ? null : seat,
                    selected == null ? null : seatStatus(selected.seats().get(seat)), amount, source, selected == null ? null : queriedAt));
            trains = List.of(); stations = List.of(); train = null; seat = null; prices = Map.of();
            more = false; page = 0; mayRetry = true;
            if (roundTrip && !back) {
                Station oldFrom = from; from = to; to = oldFrom;
                String oldOrigin = origin; origin = destination; destination = oldOrigin;
                hint = "已记录去程。\n";
                advance();
            } else step = Step.DONE;
        }

        String seatLabel(String key) {
            return key + " · " + seatStatus(train.seats().get(key)) + " · " +
                    (prices.containsKey(key) ? "¥" + money(prices.get(key)) + "/人" : "票价待核实");
        }

        List<String> options() {
            List<String> choices = new ArrayList<>();
            switch (step) {
                case MODE -> choices.addAll(List.of("仅查单程", "查询往返"));
                case FROM, TO -> stations.forEach(st -> choices.add(stationLabel(st)));
                case TRAINS -> {
                    trains.forEach(t -> choices.add(trainLabel(t)));
                    if (more) choices.add(NEXT);
                    if (page > 0) choices.add(PREV);
                    choices.add(DATE); choices.add(FROM); choices.add(TO);
                }
                case SEATS -> {
                    train.seats().forEach((key, value) -> { if (fits(value, people)) choices.add(seatLabel(key)); });
                    choices.add(OTHER);
                }
                case PRICE -> {
                    choices.add(MANUAL); if (mayRetry) choices.add(RETRY); choices.add(NO_PRICE);
                }
                case MANUAL -> { }
                case EMPTY -> choices.addAll(List.of(DATE, FROM, TO));
                case ERROR -> { if (mayRetry) choices.add(RETRY); choices.add(MANUAL); }
                case DATE, DONE -> { }
            }
            if (step != Step.DONE && step != Step.MANUAL) choices.add(SKIP);
            return List.copyOf(choices);
        }

        String prompt(State state) {
            String context = direction() + " · " + travelDate() + " · " + name(true) + " → " + name(false) + " · " + people + " 人\n";
            return switch (step) {
                case MODE -> "需要查询单程还是往返火车票？";
                case DATE -> direction() + "哪天乘车？请输入 YYYY-MM-DD" + (returning() ? "，返程日期须在 " + date + " 当天或之后。" : "。");
                case FROM, TO -> context + "请确认" + (step == Step.FROM ? "出发站" : "到达站") + "。也可输入其他站名或三字码。";
                case TRAINS -> context + "请选择车次（第 " + (page + 1) + " 页）。查询时间 " + queriedAt + "。";
                case SEATS -> context + train.code() + " " + times(train) + "，请选择席别。价格按成人单人单程计算。";
                case PRICE -> context + train.code() + " " + seat + " 暂无已核实票价。";
                case MANUAL -> context + "请输入单人单程票价（元），例如 54.50。输入“跳过”可略过本程。";
                case EMPTY -> context + "可调整车站、日期或跳过本程。";
                case ERROR -> context + (mayRetry ? "铁路查询服务暂未返回有效数据。" : "铁路查询服务限制了本次访问。")
                        + "当前车次、时刻及余票未知。";
                case DONE -> summary(state);
            };
        }
    }
}
