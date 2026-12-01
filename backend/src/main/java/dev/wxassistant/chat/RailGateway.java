package dev.wxassistant.chat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

interface RailGateway {
    record Station(String name, String code) {}
    record Train(String code, String from, String to, String departure, String arrival,
                 String duration, Map<String, String> seats) {}

    List<Station> stations(String query);
    List<Train> trains(String from, String to, String date);
    Map<String, Long> prices(Train train, String date);

    static Long cents(String amount) {
        if (amount == null || !amount.matches("[0-9]{1,6}(?:\\.[0-9]{1,2})?")) return null;
        BigDecimal value = new BigDecimal(amount);
        return value.signum() == 0 ? null : value.movePointRight(2).longValueExact();
    }

    class Unavailable extends RuntimeException {
        final boolean mayRetry;

        Unavailable(boolean mayRetry) {
            super(mayRetry ? "铁路查询服务暂时未返回有效数据" : "铁路查询服务限制了本次访问");
            this.mayRetry = mayRetry;
        }
    }
}
