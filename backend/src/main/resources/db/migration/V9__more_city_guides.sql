ALTER TABLE conversations
    ADD COLUMN city_name VARCHAR(60),
    ADD COLUMN city_guide_location JSON,
    ADD CONSTRAINT chk_conversation_city_guide CHECK (
        (mode = 'CITY_GUIDE' AND channel = 'WEB' AND city_name IS NOT NULL AND CHAR_LENGTH(city_name) > 0)
        OR (mode <> 'CITY_GUIDE' AND city_name IS NULL AND city_guide_location IS NULL)
    );
