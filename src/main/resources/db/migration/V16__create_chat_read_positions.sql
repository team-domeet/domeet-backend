ALTER TABLE chat_messages
    ADD CONSTRAINT uq_chat_messages_room_message UNIQUE (chat_room_id, id);

CREATE TABLE chat_read_positions (
    participant_id BIGINT PRIMARY KEY,
    chat_room_id BIGINT NOT NULL,
    last_read_message_id BIGINT NOT NULL,
    last_read_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_chat_read_positions_room_participant FOREIGN KEY (chat_room_id, participant_id)
        REFERENCES group_chat_members (chat_room_id, id),
    CONSTRAINT fk_chat_read_positions_room_message FOREIGN KEY (chat_room_id, last_read_message_id)
        REFERENCES chat_messages (chat_room_id, id) ON DELETE CASCADE
);
