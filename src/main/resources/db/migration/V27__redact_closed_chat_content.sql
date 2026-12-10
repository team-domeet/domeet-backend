WITH closed_rooms AS (
    SELECT room.id, COALESCE(room.closed_at, g.disbanded_at, request.ended_at) AS closed_at
    FROM group_chat_rooms room
    LEFT JOIN groups g ON g.id = room.group_id AND g.status = 'DISBANDED'
    LEFT JOIN match_requests request ON request.id = room.match_request_id AND request.status = 'ENDED'
    WHERE room.closed_at IS NOT NULL OR g.disbanded_at IS NOT NULL OR request.ended_at IS NOT NULL
), redacted AS (
    UPDATE chat_messages message
    SET content = NULL, image_count = 0, image_digest = NULL, is_deleted = TRUE,
        deleted_at = GREATEST(message.created_at, room.closed_at)
    FROM closed_rooms room
    WHERE message.chat_room_id = room.id AND NOT message.is_deleted
)
DELETE FROM chat_message_images image
USING chat_messages message, closed_rooms room
WHERE image.message_id = message.id AND message.chat_room_id = room.id;
