package com.domeet.backend.domain.chat.controller;

import com.domeet.backend.domain.chat.controller.docs.ChatApi;
import com.domeet.backend.domain.chat.dto.ChatResponse;
import com.domeet.backend.domain.chat.service.ChatService;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatController implements ChatApi {
	private final ChatService chats;

	public ChatController(ChatService chats) {
		this.chats = chats;
	}

	@Override
	public ResponseEntity<List<ChatResponse.RoomSummary>> listRooms(String authorization) {
		var rooms = chats.listRooms(authorization).stream()
				.map(room -> new ChatResponse.RoomSummary(room.roomId(), room.groupId(), room.groupName(),
						room.profileImageKey()))
				.toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(rooms);
	}
}
