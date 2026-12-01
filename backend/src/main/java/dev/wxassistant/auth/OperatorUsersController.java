package dev.wxassistant.auth;

import dev.wxassistant.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

@RestController
@RequestMapping("/api/admin/users")
class OperatorUsersController {

    private static final int PAGE_SIZE = 25;
    private final JdbcClient jdbc;

    OperatorUsersController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    UserPage users(@RequestParam(defaultValue = "0") int page) {
        if (page < 0 || page > 100_000) throw new ApiException(400, "页码无效。");
        long total = jdbc.sql("SELECT COUNT(*) FROM users WHERE account_role = 'USER'").query(Long.class).single();
        List<UserRow> users = jdbc.sql("""
                SELECT u.id, (u.password_hash IS NULL) AS guest,
                    CASE WHEN u.password_hash IS NOT NULL THEN u.username END AS username,
                    u.created_at, u.last_seen_at,
                    (SELECT COUNT(*) FROM conversations c WHERE c.user_id = u.id) AS conversations,
                    (SELECT COUNT(*) FROM conversation_messages m
                        JOIN conversations c ON c.id = m.conversation_id WHERE c.user_id = u.id) AS messages
                FROM users u WHERE u.account_role = 'USER'
                ORDER BY u.id DESC LIMIT :limit OFFSET :offset
                """)
                .param("limit", PAGE_SIZE)
                .param("offset", page * PAGE_SIZE)
                .query((rs, row) -> {
                    var lastSeen = rs.getObject("last_seen_at", LocalDateTime.class);
                    return new UserRow(rs.getLong("id"), rs.getString("username"), rs.getBoolean("guest"),
                            rs.getObject("created_at", LocalDateTime.class),
                            lastSeen == null ? null : lastSeen.toInstant(ZoneOffset.UTC),
                            rs.getLong("conversations"), rs.getLong("messages"));
                })
                .list();
        return new UserPage(users, page, PAGE_SIZE, total);
    }

    record UserRow(long id, String username, boolean guest, LocalDateTime createdAt, Instant lastSeenAt,
                   long conversations, long messages) {}
    record UserPage(List<UserRow> items, int page, int pageSize, long total) {}
}
