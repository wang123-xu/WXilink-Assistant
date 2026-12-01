package dev.wxassistant.auth;

import dev.wxassistant.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;

@Service
class AccountService {

    private static final Logger LOG = LoggerFactory.getLogger(AccountService.class);
    private final JdbcClient jdbc;
    private final PasswordEncoder passwords;
    private final SecureRandom random = new SecureRandom();

    AccountService(JdbcClient jdbc, PasswordEncoder passwords) {
        this.jdbc = jdbc;
        this.passwords = passwords;
    }

    record Account(long id, String username, String role) {}
    private record Credential(String username, String hash, String role) {}

    @Bean
    UserDetailsService accountDetails() {
        return username -> jdbc.sql("""
                SELECT username, password_hash, account_role FROM users WHERE username = :username AND password_hash IS NOT NULL
                """)
            .param("username", username)
            .query((rs, row) -> new Credential(rs.getString(1), rs.getString(2), rs.getString(3)))
            .optional()
            .map(user -> User.withUsername(user.username()).password(user.hash()).roles(user.role()).build())
            .orElseThrow(() -> new UsernameNotFoundException("Account unavailable"));
    }

    @Bean
    ApplicationRunner initializeAdmin(@Value("${assistant.admin.username:}") String username,
                                      @Value("${assistant.admin.password:}") String password) {
        return args -> {
            if (username.isBlank() && password.isBlank()) {
                return;
            }
            String name = validUsername(username);
            if (find(name).isEmpty()) {
                create(name, validPassword(password), "ADMIN");
                return;
            }
            if (!"ADMIN".equals(account(name).role())) {
                throw new IllegalStateException("Configured administrator name is occupied.");
            }
        };
    }

    Account guest() {
        String name = "guest-" + UUID.randomUUID().toString().replace("-", "").substring(0, 26);
        jdbc.sql("INSERT INTO users (username, password_hash, account_role) VALUES (:name, NULL, 'USER')")
                .param("name", name).update();
        return account(name);
    }

    Account account(String username) {
        return find(username).orElseThrow(() -> new ApiException(401, "请先登录。"));
    }

    void recordPublicAccess(long id) {
        try {
            jdbc.sql("""
                    UPDATE users SET last_seen_at = UTC_TIMESTAMP(6)
                    WHERE id = :id AND account_role = 'USER'
                        AND (last_seen_at IS NULL OR last_seen_at <= UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE)
                    """).param("id", id).update();
        } catch (DataAccessException error) {
            LOG.warn("Could not record recent account access.");
        }
    }

    private java.util.Optional<Account> find(String username) {
        return jdbc.sql("SELECT id, username, account_role FROM users WHERE username = :name")
            .param("name", username)
            .query((rs, row) -> new Account(rs.getLong(1), rs.getString(2), rs.getString(3)))
            .optional();
    }

    @Transactional
    Account register(String username, String password, String invite) {
        String name = validUsername(username);
        String checked = validPassword(password);
        String code = invite == null ? "" : invite.strip();
        if (!code.matches("[A-Za-z0-9_-]{24}")) {
            throw new ApiException(400, "邀请码无效或已过期。");
        }

        int consumed = jdbc.sql("DELETE FROM invites WHERE token_hash = :hash AND expires_at > UTC_TIMESTAMP(6)")
            .param("hash", digest(code))
            .update();
        if (consumed != 1) {
            throw new ApiException(400, "邀请码无效或已过期。");
        }

        create(name, checked, "USER");
        return account(name);
    }

    String invite(String username) {
        byte[] bytes = new byte[18];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.sql("""
                INSERT INTO invites (token_hash, created_by, expires_at)
                VALUES (:hash, :admin, UTC_TIMESTAMP(6) + INTERVAL 7 DAY)
                """)
            .param("hash", digest(code))
            .param("admin", account(username).id())
            .update();
        return code;
    }

    static String normalize(String username) {
        return username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
    }

    private static String validUsername(String username) {
        String name = normalize(username);
        if (name.startsWith("guest-") || !name.matches("[a-z0-9][a-z0-9_.-]{2,31}")) {
            throw new ApiException(400, "用户名须为 3 到 32 个字母、数字或 ._-，并以字母或数字开头。");
        }
        return name;
    }

    private static String validPassword(String password) {
        if (password == null || password.length() < 10 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(400, "密码至少 10 个字符，UTF-8 编码后最多 72 字节。");
        }
        return password;
    }

    private void create(String username, String password, String role) {
        try {
            jdbc.sql("INSERT INTO users (username, password_hash, account_role) VALUES (:name, :hash, :role)")
                .param("name", username)
                .param("hash", passwords.encode(password))
                .param("role", role)
                .update();
        } catch (DuplicateKeyException error) {
            throw new ApiException(409, "该用户名已被注册。");
        }
    }

    private static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
