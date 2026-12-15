package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.ChatMessageImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ChatMessageImageRepository extends JpaRepository<ChatMessageImage, Long> {
	@Modifying
	@Query("delete from ChatMessageImage i where i.messageId = :messageId")
	void deleteForMessage(long messageId);

	@Modifying
	@Query("delete from ChatMessageImage i where i.messageId in (select m.id from ChatMessage m where m.chatRoomId = :roomId)")
	void deleteForRoom(long roomId);
}
