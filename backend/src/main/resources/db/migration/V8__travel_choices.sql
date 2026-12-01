ALTER TABLE conversation_messages ADD COLUMN travel_ui JSON NULL;
ALTER TABLE conversations MODIFY travel_state MEDIUMTEXT;
