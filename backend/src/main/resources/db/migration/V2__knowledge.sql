CREATE TABLE knowledge_documents (
    id VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    title VARCHAR(240) NOT NULL,
    original_file MEDIUMBLOB NOT NULL,
    status VARCHAR(12) NOT NULL,
    error VARCHAR(500),
    lease_token VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin,
    lease_until TIMESTAMP(6),
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    INDEX knowledge_document_queue (status, lease_until, created_at),
    CHECK (status IN ('QUEUED', 'PROCESSING', 'READY', 'FAILED'))
);

CREATE TABLE knowledge_chunks (
    id VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    document_id VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    ordinal INT NOT NULL,
    location VARCHAR(100) NOT NULL,
    excerpt TEXT NOT NULL,
    embedding VARBINARY(4096) NOT NULL,
    UNIQUE KEY knowledge_document_chunk (document_id, ordinal),
    FOREIGN KEY (document_id) REFERENCES knowledge_documents (id) ON DELETE CASCADE
);

CREATE TABLE knowledge_index_state (
    id TINYINT PRIMARY KEY,
    epoch VARCHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    revision BIGINT NOT NULL,
    applied_revision BIGINT NOT NULL
);

INSERT INTO knowledge_index_state (id, epoch, revision, applied_revision) VALUES (1, UUID(), 0, 0);

CREATE TABLE knowledge_index_changes (
    chunk_id VARCHAR(48) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    revision BIGINT NOT NULL,
    INDEX knowledge_change_revision (revision)
);
