package dev.wxassistant.knowledge;

import dev.wxassistant.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.Types;
import java.util.Base64;
import java.util.regex.Pattern;

@Service
class ModelSettings {

    private static final Pattern MODEL = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_./:-]{0,127}");
    private static final Pattern KEY = Pattern.compile("[!-~]{1,500}");
    private static final byte[] CONTEXT = "wxassistant:llm-api-key:v1".getBytes(StandardCharsets.UTF_8);
    private static final int NONCE_BYTES = 12;

    private final JdbcClient jdbc;
    private final String environmentModel;
    private final String environmentKey;
    private final SecretKeySpec storageKey;
    private final SecureRandom random = new SecureRandom();

    ModelSettings(JdbcClient jdbc,
                  @Value("${assistant.model.chat:${DASH_SCOPE_MODEL:qwen-plus}}") String model,
                  @Value("${assistant.model.api-key:${DASHSCOPE_API_KEY:}}") String apiKey,
                  @Value("${LLM_CONFIG_KEY:}") String encodedStorageKey) {
        this.jdbc = jdbc;
        this.environmentModel = model.isBlank() ? "qwen-plus" : model.strip();
        this.environmentKey = apiKey.strip();
        this.storageKey = storageKey(encodedStorageKey);
    }

    Effective read() {
        var saved = jdbc.sql("SELECT chat_model, encrypted_api_key FROM llm_settings WHERE id = 1")
                .query((row, index) -> new Saved(row.getString(1), row.getBytes(2)))
                .optional();
        if (saved.isEmpty()) return new Effective(environmentModel, environmentKey);
        var item = saved.get();
        String key = item.encryptedKey() == null ? environmentKey : unseal(item.encryptedKey());
        return new Effective(item.model(), key);
    }

    Status status() {
        var settings = read();
        return new Status(settings.model(), !settings.apiKey().isBlank(), storageKey != null);
    }

    Status save(String modelInput, String keyInput) {
        String model = modelInput == null ? "" : modelInput.strip();
        if (!MODEL.matcher(model).matches()) {
            throw new ApiException(400, "请输入有效的模型 ID。");
        }
        String apiKey = keyInput == null ? "" : keyInput.strip();
        if (!apiKey.isEmpty() && !KEY.matcher(apiKey).matches()) {
            throw new ApiException(400, "API 密钥包含无效字符或长度超限。");
        }
        byte[] encrypted = apiKey.isEmpty() ? null : seal(apiKey);
        jdbc.sql("""
                INSERT INTO llm_settings (id, chat_model, encrypted_api_key)
                VALUES (1, :model, :secret)
                ON DUPLICATE KEY UPDATE chat_model = :model,
                    encrypted_api_key = COALESCE(:secret, encrypted_api_key)
                """).param("model", model).param("secret", encrypted, Types.VARBINARY).update();
        return status();
    }

    private byte[] seal(String value) {
        var nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            byte[] ciphertext = cipher(Cipher.ENCRYPT_MODE, nonce).doFinal(value.getBytes(StandardCharsets.UTF_8));
            return ByteBuffer.allocate(nonce.length + ciphertext.length).put(nonce).put(ciphertext).array();
        } catch (GeneralSecurityException error) {
            throw unavailable();
        }
    }

    private String unseal(byte[] encrypted) {
        if (encrypted.length <= NONCE_BYTES) throw unavailable();
        var buffer = ByteBuffer.wrap(encrypted);
        var nonce = new byte[NONCE_BYTES];
        buffer.get(nonce);
        var ciphertext = new byte[buffer.remaining()];
        buffer.get(ciphertext);
        try {
            return new String(cipher(Cipher.DECRYPT_MODE, nonce).doFinal(ciphertext), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException error) {
            throw unavailable();
        }
    }

    private Cipher cipher(int mode, byte[] nonce) throws GeneralSecurityException {
        if (storageKey == null) throw unavailable();
        var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(mode, storageKey, new GCMParameterSpec(128, nonce));
        cipher.updateAAD(CONTEXT);
        return cipher;
    }

    private static SecretKeySpec storageKey(String encoded) {
        if (encoded.isBlank()) return null;
        try {
            var raw = Base64.getDecoder().decode(encoded.strip());
            if (raw.length == 32) return new SecretKeySpec(raw, "AES");
        } catch (IllegalArgumentException ignored) {
            // Expose invalid configuration without exposing credential material.
        }
        throw new IllegalArgumentException("LLM_CONFIG_KEY must encode 32 bytes");
    }

    private ApiException unavailable() {
        return new ApiException(503, "模型密钥存储不可用，请检查本机的 LLM_CONFIG_KEY。");
    }

    record Effective(String model, String apiKey) {}
    record Status(String model, boolean keyConfigured, boolean secretStorageAvailable) {}
    private record Saved(String model, byte[] encryptedKey) {}
}
