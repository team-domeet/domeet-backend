package com.domeet.backend.domain.chat.controller;

import com.domeet.backend.domain.chat.controller.docs.ChatApi;
import com.domeet.backend.domain.chat.dto.ChatResponse;
import com.domeet.backend.domain.chat.dto.ChatRequest;
import com.domeet.backend.domain.chat.service.ChatMessageService;
import com.domeet.backend.domain.chat.service.ChatService;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatController implements ChatApi {
	private final ChatService chats;
	private final ChatMessageService messages;

	public ChatController(ChatService chats, ChatMessageService messages) {
		this.chats = chats;
		this.messages = messages;
	}

	@Override
	public ResponseEntity<Void> deleteMessage(String authorization, long roomId, long messageId) {
		messages.deleteForEveryone(authorization, roomId, messageId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> markRead(String authorization, long roomId, ChatRequest.ReadPosition request) {
		messages.markRead(authorization, roomId, request.messageId());
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<ChatResponse.MessageHistory> listMessages(String authorization, long roomId, String cursor) {
		var history = messages.listHistory(authorization, roomId, cursor);
		var items = history.messages().stream()
				.map(message -> new ChatResponse.HistoryMessage(message.id(), message.senderUserId(),
						message.content(), message.createdAt(), message.unreadParticipantCount()))
				.toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new ChatResponse.MessageHistory(items, history.nextCursor()));
	}

	@Override
	public ResponseEntity<ChatResponse.SentMessage> sendMessage(String authorization, long roomId, ChatRequest.TextMessage request) {
		var message = messages.send(authorization, roomId, request.clientMessageId(), request.content());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new ChatResponse.SentMessage(message.id(), message.roomId(), message.clientMessageId(),
						message.content(), message.createdAt()));
	}

	@Override
	public ResponseEntity<List<ChatResponse.RoomSummary>> listRooms(String authorization) {
		var rooms = chats.listRooms(authorization).stream()
				.map(room -> new ChatResponse.RoomSummary(room.roomId(), room.groupId(), room.groupName(),
						room.profileImageKey(), room.unreadCount(), room.lastMessagePreview(), room.lastMessageAt()))
				.toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(rooms);
	}
}
