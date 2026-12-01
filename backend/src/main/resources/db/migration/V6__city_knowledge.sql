ALTER TABLE conversations
    ADD COLUMN city_slug VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin,
    ADD CONSTRAINT chk_conversation_city CHECK (
        (mode = 'CITY' AND channel = 'WEB' AND city_slug IS NOT NULL)
        OR (mode <> 'CITY' AND city_slug IS NULL)
    );

ALTER TABLE knowledge_documents
    ADD COLUMN knowledge_scope VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL DEFAULT 'shared',
    ADD COLUMN seed_version CHAR(64) CHARACTER SET ascii COLLATE ascii_bin,
    ADD COLUMN seed_failures INT NOT NULL DEFAULT 0,
    ADD COLUMN seed_retry_at TIMESTAMP(6),
    ADD INDEX knowledge_document_scope (knowledge_scope, status),
    ADD CONSTRAINT chk_knowledge_document_scope CHECK (
        (knowledge_scope = 'shared' AND seed_version IS NULL)
        OR (knowledge_scope <> 'shared' AND seed_version IS NOT NULL)
    );

ALTER TABLE knowledge_chunks
    ADD COLUMN source_title VARCHAR(240),
    ADD COLUMN source_url VARCHAR(2048);
