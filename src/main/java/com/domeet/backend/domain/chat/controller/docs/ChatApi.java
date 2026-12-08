package com.domeet.backend.domain.chat.controller.docs;

import com.domeet.backend.domain.chat.dto.ChatResponse;
import com.domeet.backend.global.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;

@RequestMapping("/api/v1/chat-rooms")
public interface ChatApi {
	@Operation(operationId = "listChatRooms", summary = "내 우리 그룹 채팅방 목록 조회",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "활성 참여 채팅방 목록",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					array = @ArraySchema(schema = @Schema(implementation = ChatResponse.RoomSummary.class))))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping
	ResponseEntity<List<ChatResponse.RoomSummary>> listRooms(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization);
}
