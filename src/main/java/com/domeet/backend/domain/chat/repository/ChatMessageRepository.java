package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.ChatMessage;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
	Optional<ChatMessage> findByChatRoomIdAndSenderParticipantIdAndClientMessageId(
			long chatRoomId, long senderParticipantId, UUID clientMessageId);
}
