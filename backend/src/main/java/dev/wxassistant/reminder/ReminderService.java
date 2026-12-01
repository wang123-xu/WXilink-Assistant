package dev.wxassistant.reminder;

import dev.wxassistant.ApiException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
class ReminderService {
    private static final int TITLE_LIMIT = 120;
    private static final Instant MAX_DUE_AT = Instant.parse("9999-12-31T23:59:59.999Z");
    private static final Pattern ID_PATTERN = Pattern.compile("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    private static final RowMapper<Reminder> REMINDER_ROW = (rs, row) -> {
        LocalDateTime completed = rs.getObject("completed_at", LocalDateTime.class);
        return new Reminder(rs.getString("id"), rs.getString("title"),
                rs.getObject("due_at", LocalDateTime.class).toInstant(ZoneOffset.UTC),
                completed == null ? null : completed.toInstant(ZoneOffset.UTC));
    };

    private final JdbcClient jdbc;

    ReminderService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<Reminder> list(long userId) {
        return jdbc.sql("""
                SELECT id, title, due_at, completed_at FROM reminders
                WHERE user_id = :user ORDER BY due_at, id
                """).param("user", userId).query(REMINDER_ROW).list();
    }

    Reminder create(long userId, String inputTitle, Instant dueAt) {
        String title = inputTitle == null ? "" : inputTitle.strip();
        if (title.isBlank() || title.codePointCount(0, title.length()) > TITLE_LIMIT) {
            throw new ApiException(400, "请输入 1 至 120 字的提醒标题。");
        }
        Instant due = dueAt == null ? null : dueAt.truncatedTo(ChronoUnit.MILLIS);
        if (due == null || due.isAfter(MAX_DUE_AT) || !due.isAfter(Instant.now())) {
            throw new ApiException(400, "请选择晚于当前时间的有效提醒时间。");
        }

        String id = UUID.randomUUID().toString();
        jdbc.sql("INSERT INTO reminders (id, user_id, title, due_at) VALUES (:id, :user, :title, :due)")
                .param("id", id).param("user", userId).param("title", title)
                .param("due", LocalDateTime.ofInstant(due, ZoneOffset.UTC)).update();
        return new Reminder(id, title, due, null);
    }

    @Transactional
    public Reminder complete(long userId, String id) {
        checkId(id);
        jdbc.sql("""
                UPDATE reminders SET completed_at = COALESCE(completed_at, UTC_TIMESTAMP(3))
                WHERE id = :id AND user_id = :user
                """).param("id", id).param("user", userId).update();
        return jdbc.sql("""
                SELECT id, title, due_at, completed_at FROM reminders WHERE id = :id AND user_id = :user
                """).param("id", id).param("user", userId).query(REMINDER_ROW).optional()
                .orElseThrow(ReminderService::notFound);
    }

    void delete(long userId, String id) {
        checkId(id);
        int removed = jdbc.sql("DELETE FROM reminders WHERE id = :id AND user_id = :user")
                .param("id", id).param("user", userId).update();
        if (removed == 0) {
            throw notFound();
        }
    }

    private static void checkId(String id) {
        if (!ID_PATTERN.matcher(id).matches()) {
            throw notFound();
        }
    }

    private static ApiException notFound() {
        return new ApiException(404, "找不到这条提醒。");
    }

    record Reminder(String id, String title, Instant dueAt, Instant completedAt) {}
}
