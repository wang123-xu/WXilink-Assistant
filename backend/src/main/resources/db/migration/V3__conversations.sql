CREATE TABLE conversations (
    id CHAR(36) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    channel VARCHAR(10) NOT NULL,
    channel_key VARCHAR(64),
    mode VARCHAR(10) NOT NULL,
    title VARCHAR(120) NOT NULL,
    travel_state TEXT,
    revision BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_conversation_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT uq_channel_conversation UNIQUE (user_id, channel, channel_key, mode)
) DEFAULT CHARACTER SET utf8mb4;

CREATE INDEX ix_conversations_user ON conversations(user_id, channel, updated_at);

CREATE TABLE conversation_messages (
    id CHAR(36) PRIMARY KEY,
    conversation_id CHAR(36) NOT NULL,
    position_no BIGINT NOT NULL,
    role VARCHAR(12) NOT NULL,
    request_id VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin,
    content TEXT NOT NULL,
    citations TEXT,
    plan TEXT,
    CONSTRAINT fk_message_conversation FOREIGN KEY (conversation_id) REFERENCES conversations(id) ON DELETE CASCADE,
    CONSTRAINT uq_message_position UNIQUE (conversation_id, position_no),
    CONSTRAINT uq_message_request UNIQUE (conversation_id, request_id, role)
) DEFAULT CHARACTER SET utf8mb4;

CREATE TABLE wechat_bindings (
    user_id BIGINT PRIMARY KEY,
    sender_key CHAR(64) NOT NULL,
    mode VARCHAR(10) NOT NULL,
    CONSTRAINT fk_binding_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT uq_wechat_sender UNIQUE (sender_key)
);

CREATE TABLE wechat_receipts (
    user_id BIGINT NOT NULL,
    sender_key CHAR(64) NOT NULL,
    message_id BIGINT NOT NULL,
    PRIMARY KEY (user_id, sender_key, message_id),
    CONSTRAINT fk_receipt_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
