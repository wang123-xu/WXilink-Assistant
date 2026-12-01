package dev.wxassistant.chat;

import dev.wxassistant.ApiException;
import dev.wxassistant.chat.ConversationTypes.Budget;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TripBudget {
    static final List<String> CATEGORIES = List.of("住宿", "餐饮", "景点门票", "市内交通");
    static final String RAIL = "已选铁路交通";
    private static final String NUMBER = "(?:\\d+(?:\\.\\d+)?(?:[千万元kKwW])?|[零〇一二两三四五六七八九十百千万]+(?:点[零一二三四五六七八九]+)?)";
    private static final String COUNT = "(\\d{1,3}|[零一二两三四五六七八九十百]{1,4})";
    private static final Pattern PEOPLE = Pattern.compile(COUNT + "\\s*(?:个?人|位|名|口)");
    private static final Pattern FAMILY = Pattern.compile(COUNT + "大" + COUNT + "小");
    private static final Pattern PER_PERSON = Pattern.compile("人均|每人|每位|每个人|一人(?:预算|限额)|[/／]\\s*人|一个人(?:的)?预算");
    private static final Pattern TOTAL = Pattern.compile("全程|总共|一共|合计|总额|总计|总预算|预算总|总价|全团|全员|全家|所有人|合起来|一起(?:的)?预算|共同预算|(?:人|位)总");
    private static final Pattern HARD = Pattern.compile("不超|不能超|最多|上限|硬性|硬约束|严格|封顶|以内|以下|控制在|不高于|不得超|不能多于");
    private static final Pattern REFERENCE = Pattern.compile("参考|左右|上下|大约|大概|可超|可以超|弹性|软预算|不限死");
    private static final Pattern AMOUNT = Pattern.compile("(?<![.\\d\\-负])(" + NUMBER + ")(?![.\\d])\\s*(?:人民币|元|块钱|块|圆)");
    private static final Pattern PREFIXED = Pattern.compile("(?:预算|参考|上限|封顶|不超过|不超|控制在|最多|人均|每人|总共|合计|一共|总额|[¥￥])\\s*(?:[:：]|改到|改成|调整为|提高到|降低到|约为|是|为|约|大概|大约)?\\s*(" + NUMBER + ")(?![.\\d人名位天年月号日])");

    private TripBudget() {}

    record Spec(long amountCents, int people, boolean perPerson, boolean hardCap) {
        Spec {
            if (amountCents < 0 || amountCents > 1_000_000_000L || people < 1 || people > 100) {
                throw new ApiException(400, "预算支持 0–1000 万元，出行人数支持 1–100 人。");
            }
        }

        long groupCents() {
            return amountCents * (perPerson ? people : 1);
        }
    }

    record Choice(String label, List<Budget> budget, long totalCents, long availableAfterRailCents,
                  long deficitCents, boolean blocked) {
        String describe() {
            var lines = new ArrayList<String>();
            lines.add(label + " · 扣除已计铁路费用后可用 " + money(availableAfterRailCents) + " 元");
            budget.forEach(item -> lines.add(item.item() + " " + money(cents(item.estimatedCny())) + " 元"));
            lines.add("全员合计 " + money(totalCents) + " 元");
            if (deficitCents > 0) lines.add("还差 " + money(deficitCents) + " 元" + (blocked ? "，超过预算上限" : "，超过参考预算"));
            return String.join("，", lines);
        }
    }

    static Spec parse(String input, Spec previous) {
        if (input == null) return previous;
        String text = normalize(input);
        String amount = capture(AMOUNT, text);
        if (amount == null) amount = capture(PREFIXED, text);
        if (amount == null && previous == null) return null;
        long amountCents = previous == null ? 0 : previous.amountCents();
        if (amount != null) {
            try {
                amountCents = numeric(amount).movePointRight(2).longValueExact();
            } catch (ArithmeticException | IllegalArgumentException e) {
                throw new ApiException(400, "请填写精确到分的人民币预算。");
            }
        }
        boolean perPerson = PER_PERSON.matcher(text).find() || (!TOTAL.matcher(text).find() && previous != null && previous.perPerson());
        boolean hard = HARD.matcher(text).find() || (!REFERENCE.matcher(text).find() && previous != null && previous.hardCap());
        return new Spec(amountCents, parsePeople(text, previous == null ? 1 : previous.people()), perPerson, hard);
    }

    static boolean explicitScope(String input) {
        return input != null && (PER_PERSON.matcher(input).find() || TOTAL.matcher(input).find());
    }

    static int parsePeople(String input, int previous) {
        if (input == null) return previous;
        String text = normalize(input);
        Matcher family = FAMILY.matcher(text);
        Matcher count = PEOPLE.matcher(text);
        int value;
        if (family.find()) value = numeric(family.group(1)).intValue() + numeric(family.group(2)).intValue();
        else if (count.find()) value = numeric(count.group(1)).intValue();
        else if (text.contains("独自") || text.contains("独行") || text.contains("单人")) value = 1;
        else if (text.contains("双人")) value = 2;
        else return previous;
        if (value < 1 || value > 100) throw new ApiException(400, "出行人数支持 1–100 人。");
        return value;
    }

    private static String capture(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        String last = null;
        while (matcher.find()) last = matcher.group(1);
        return last;
    }

    private static String normalize(String input) {
        return Normalizer.normalize(input, Normalizer.Form.NFKC).strip()
                .replaceAll("(?<=\\d),(?=\\d{3}(?:\\D|$))", "");
    }

    private static BigDecimal numeric(String input) {
        if (Character.isDigit(input.charAt(0))) {
            char suffix = input.charAt(input.length() - 1);
            int multiplier = switch (suffix) {
                case '千', 'k', 'K' -> 1000;
                case '万', 'w', 'W' -> 10000;
                default -> 1;
            };
            String digits = multiplier == 1 && suffix != '元' ? input : input.substring(0, input.length() - 1);
            return new BigDecimal(digits).multiply(BigDecimal.valueOf(multiplier));
        }
        String text = input.replace('两', '二').replace('〇', '零');
        String[] parts = text.split("点", -1);
        long total = 0, section = 0, number = 0, lastUnit = 1;
        boolean zero = false;
        for (char c : parts[0].toCharArray()) {
            int digit = "零一二三四五六七八九".indexOf(c);
            if (digit >= 0) {
                if (digit == 0) zero = true;
                number = number * 10 + digit;
            } else {
                long unit = switch (c) { case '十' -> 10; case '百' -> 100; case '千' -> 1000; case '万' -> 10000; default -> throw new IllegalArgumentException(); };
                if (unit == 10000) {
                    total += (section + number) * unit;
                    section = 0;
                } else section += (number == 0 ? 1 : number) * unit;
                lastUnit = unit;
                number = 0;
                zero = false;
            }
        }
        // In colloquial amounts 三千五 means 3,500, 三千零五 means 3,005.
        long integer = total + section + number * (number < 10 && !zero && lastUnit >= 100 ? lastUnit / 10 : 1);
        if (parts.length == 1) return BigDecimal.valueOf(integer);
        var decimal = new StringBuilder(integer + ".");
        for (char c : parts[1].toCharArray()) decimal.append("零一二三四五六七八九".indexOf(c));
        return new BigDecimal(decimal.toString());
    }

    static List<Choice> choices(Spec spec, int days, long railGroupTotalCents) {
        if (days < 1 || days > 30 || railGroupTotalCents < 0) throw new IllegalArgumentException("Invalid trip dimensions");
        return List.of(allocate(spec, days, railGroupTotalCents, true), allocate(spec, days, railGroupTotalCents, false));
    }

    private static Choice allocate(Spec spec, int days, long rail, boolean economical) {
        int nights = days - 1;
        int personDays = days * spec.people();
        int roomNights = (spec.people() + 1) / 2 * nights;
        long[] base = {roomNights * (economical ? 12000L : 20000L), personDays * (economical ? 4500L : 6500L),
                personDays * (economical ? 0L : 3000L), personDays * (economical ? 1200L : 2000L)};
        long baseline = java.util.Arrays.stream(base).sum();
        long available = spec.groupCents() - rail;
        long extra = Math.max(0L, available - baseline);
        // Budget estimates saturate at plausible trip costs. A large ceiling should leave money unallocated.
        long add = Math.min(extra * (economical ? 25 : 65) / 100, baseline);
        int[] weights = nights == 0 ? new int[]{0, 40, 45, 15} : new int[]{40, 25, 25, 10};
        var items = new ArrayList<Budget>();
        if (rail > 0) items.add(new Budget(RAIL, yuan(rail)));
        long allocated = 0;
        for (int i = 0; i < base.length; i++) {
            long share = i == base.length - 1 ? add - allocated : add * weights[i] / 100;
            allocated += share;
            items.add(new Budget(CATEGORIES.get(i), yuan(base[i] + share)));
        }
        long total = rail + baseline + add;
        long deficit = Math.max(0L, total - spec.groupCents());
        return new Choice(economical ? "节省方案" : "舒适方案", List.copyOf(items), total, available, deficit, spec.hardCap() && deficit > 0);
    }

    static long cents(double amount) {
        return BigDecimal.valueOf(amount).movePointRight(2).longValueExact();
    }

    static double yuan(long cents) {
        return BigDecimal.valueOf(cents, 2).doubleValue();
    }

    static String money(long cents) {
        return BigDecimal.valueOf(cents, 2).stripTrailingZeros().toPlainString();
    }
}
