package com.domeet.backend.domain.chat.controller.docs;

import com.domeet.backend.domain.chat.dto.ChatResponse;
import com.domeet.backend.domain.chat.dto.ChatRequest;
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
import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

@RequestMapping("/api/v1/chat-rooms")
public interface ChatApi {
	@Operation(operationId = "getChatPushSettings", summary = "채팅방 푸시 음소거 조회", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "조회 완료")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "403", description = "이용 제한 계정")
	@ApiResponse(responseCode = "404", description = "채팅방 접근 불가")
	@GetMapping("/{roomId}/push-settings")
	ResponseEntity<ChatResponse.PushSettings> getPushSettings(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId);

	@Operation(operationId = "updateChatPushSettings", summary = "채팅방 푸시 음소거 변경", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "변경 완료")
	@ApiResponse(responseCode = "400", description = "잘못된 입력")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "403", description = "이용 제한 계정")
	@ApiResponse(responseCode = "404", description = "채팅방 접근 불가")
	@PutMapping(path = "/{roomId}/push-settings", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> updatePushSettings(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @Valid @RequestBody ChatRequest.PushSettings request);

	@Operation(operationId = "refreshChatView", summary = "채팅방 열람 상태 갱신", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "열람 상태 갱신 완료")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@ApiResponse(responseCode = "403", description = "이용 제한 계정")
	@ApiResponse(responseCode = "404", description = "채팅방 접근 불가")
	@PutMapping("/{roomId}/views/{viewId}")
	ResponseEntity<Void> refreshView(@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @PathVariable("viewId") UUID viewId);

	@Operation(operationId = "clearChatView", summary = "현재 기기 열람 상태 해제", security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "열람 상태 해제 완료")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 세션")
	@DeleteMapping("/views/{viewId}")
	ResponseEntity<Void> clearView(@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("viewId") UUID viewId);
	@Operation(operationId = "reportChatMessage", summary = "채팅 메시지 신고 접수",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "201", description = "신고 접수")
	@ApiResponse(responseCode = "400", description = "잘못된 신고 입력")
	@ApiResponse(responseCode = "401", description = "유효하지 않은 인증")
	@ApiResponse(responseCode = "404", description = "접근할 수 없는 채팅방 또는 메시지")
	@ApiResponse(responseCode = "409", description = "이미 접수된 미처리 신고")
	@PostMapping(path = "/{roomId}/messages/{messageId}/reports", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ChatResponse.ReportReceipt> reportMessage(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @PathVariable("messageId") long messageId,
			@Valid @RequestBody ChatRequest.MessageReport request);

	@Operation(operationId = "sendChatPhotos", summary = "채팅 사진 메시지 전송",
			description = "사진은 한 메시지에 1~10장, 원본 장당 최대 10MB다. 같은 전송 키로 동일 사진을 재전송하면 기존 메시지를 반환한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "201", description = "사진 메시지 저장")
	@ApiResponse(responseCode = "400", description = "잘못된 사진 또는 요청")
	@ApiResponse(responseCode = "404", description = "채팅방 접근 불가")
	@ApiResponse(responseCode = "409", description = "전송 키 충돌 또는 삭제된 메시지")
	@PostMapping(path = "/{roomId}/photo-messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ChatResponse.SentPhoto> sendPhotos(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @RequestParam("clientMessageId") UUID clientMessageId,
			@RequestPart("photos") List<MultipartFile> photos);

	@Operation(operationId = "readChatPhoto", summary = "채팅 사진 다운로드",
			description = "현재 참여 구간에 속한 메시지의 1부터 시작하는 사진 순서를 지정한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "최적화 JPEG", content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE,
			schema = @Schema(type = "string", format = "binary")))
	@ApiResponse(responseCode = "404", description = "조회할 수 없는 사진")
	@GetMapping(path = "/{roomId}/messages/{messageId}/photos/{position}", produces = MediaType.IMAGE_JPEG_VALUE)
	ResponseEntity<byte[]> readPhoto(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @PathVariable("messageId") long messageId, @PathVariable("position") short position);
	@Operation(operationId = "listOfficialChatReinviteCandidates", summary = "공식 매칭 채팅방 재초대 대상 조회",
			description = "같은 그룹 소속을 유지한 활성 회원 중 현재 공식방에 재초대할 수 있는 대상만 반환한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "최근 퇴장 순서의 재초대 대상",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(array = @ArraySchema(schema = @Schema(implementation = ChatResponse.ReinviteCandidate.class))))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "CHAT_REINVITE_FORBIDDEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/{roomId}/reinvite-candidates", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<List<ChatResponse.ReinviteCandidate>> listReinviteCandidates(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId);

	@Operation(operationId = "reinviteOfficialChatRoomMember", summary = "공식 매칭 채팅방 재초대",
			description = "같은 그룹의 현재 참여자가 자발적으로 퇴장한 회원을 즉시 재입장시킨다. 이미 참여 중이면 기존 참여를 유지한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "현재 참여 확보")
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "CHAT_REINVITE_FORBIDDEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping("/{roomId}/participants/{userId}")
	ResponseEntity<Void> reinviteOfficialRoomMember(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @PathVariable("userId") long userId);

	@Operation(operationId = "leaveOfficialChatRoom", summary = "공식 매칭 채팅방 퇴장",
			description = "그룹 소속을 유지하고 현재 방 참여를 종료한다. 한쪽에 남은 참여자가 없으면 방과 매칭을 종료한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "퇴장 완료")
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "CHAT_ROOM_LEAVE_UNSUPPORTED / CHAT_ROOM_LEAVE_STATE_CHANGED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@DeleteMapping("/{roomId}/participants/me")
	ResponseEntity<Void> leaveOfficialRoom(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId,
			@RequestParam(name = "expectedClosure", required = false) Boolean expectedClosure);

	@Operation(operationId = "previewOfficialChatLeave", summary = "공식 채팅방 퇴장 전 종료 여부 확인",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "현재 퇴장 결과",
			content = @Content(schema = @Schema(implementation = ChatResponse.LeavePreview.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN")
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND")
	@ApiResponse(responseCode = "409", description = "CHAT_ROOM_LEAVE_UNSUPPORTED")
	@GetMapping("/{roomId}/participants/me/leave-preview")
	ResponseEntity<ChatResponse.LeavePreview> previewOfficialRoomLeave(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId);

	@Operation(operationId = "searchChatMessages", summary = "채팅방 텍스트 메시지 검색",
			description = "현재 참여 구간에서 삭제되지 않은 텍스트를 최신순으로 최대 30건 반환한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "검색 결과와 다음 페이지 커서",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ChatResponse.MessageHistory.class)))
	@ApiResponse(responseCode = "400", description = "잘못된 검색어 또는 커서", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/{roomId}/messages/search", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ChatResponse.MessageHistory> searchMessages(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @RequestParam("keyword") String keyword,
			@RequestParam(value = "cursor", required = false) String cursor);

	@Operation(operationId = "getChatSearchSource", summary = "채팅 검색 결과 원문 조회",
			description = "선택한 메시지가 현재 참여 구간에 속하고 삭제되지 않았는지 다시 확인한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "선택한 원문 메시지",
			headers = @Header(name = "Cache-Control", schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ChatResponse.HistoryMessage.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND 또는 CHAT_MESSAGE_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/{roomId}/messages/{messageId}", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ChatResponse.HistoryMessage> getSearchSource(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @PathVariable("messageId") long messageId);

	@Operation(operationId = "syncChatMessages", summary = "채팅 재연결 시 누락 메시지 조회",
			description = "같은 방의 현재 참여 구간에 속한 기준 메시지 이후 메시지를 오래된 순서로 최대 30건 반환한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "누락 메시지와 후속 조회 기준",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ChatResponse.MessageSync.class)))
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND 또는 CHAT_MESSAGE_NOT_FOUND",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/{roomId}/messages/sync", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ChatResponse.MessageSync> syncMessages(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId,
			@Parameter(description = "마지막으로 받은 메시지 ID 또는 직전 응답의 nextAfterMessageId")
			@RequestParam("afterMessageId") long afterMessageId,
			@Parameter(description = "삭제 상태를 확인할 메시지 ID. 최대 50개")
			@RequestParam(name = "knownMessageIds", required = false) List<Long> knownMessageIds);

	@Operation(operationId = "deleteChatMessageForEveryone", summary = "채팅 메시지 모두에게 삭제",
			description = "현재 참여 구간의 본인 메시지를 최초 전송 후 24시간 이내에 삭제한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "삭제 완료 또는 이미 삭제된 본인 메시지")
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "403", description = "CHAT_MESSAGE_DELETE_FORBIDDEN", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND 또는 CHAT_MESSAGE_NOT_FOUND",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "CHAT_MESSAGE_DELETE_EXPIRED", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@DeleteMapping("/{roomId}/messages/{messageId}")
	ResponseEntity<Void> deleteMessage(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @PathVariable("messageId") long messageId);

	@Operation(operationId = "markChatReadPosition", summary = "채팅방 읽음 위치 갱신",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "204", description = "읽음 위치 처리 완료")
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND 또는 CHAT_MESSAGE_NOT_FOUND",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PutMapping(path = "/{roomId}/read-position", consumes = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<Void> markRead(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @Valid @RequestBody ChatRequest.ReadPosition request);

	@Operation(operationId = "listChatMessageHistory", summary = "채팅방 이전 메시지 조회",
			description = "현재 참여 시작 이후 메시지를 최신순으로 한 페이지에 최대 30건 반환한다.",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "200", description = "텍스트 메시지와 이전 페이지 커서",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ChatResponse.MessageHistory.class)))
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@GetMapping(path = "/{roomId}/messages", produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ChatResponse.MessageHistory> listMessages(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId,
			@Parameter(description = "같은 채팅방의 이전 응답에서 받은 nextCursor")
			@RequestParam(value = "cursor", required = false) String cursor);

	@Operation(operationId = "sendChatTextMessage", summary = "채팅방 텍스트 메시지 전송",
			security = @SecurityRequirement(name = "accessBearer"))
	@ApiResponse(responseCode = "201", description = "메시지 전송 완료 또는 동일 요청의 기존 결과",
			headers = @Header(name = HttpHeaders.CACHE_CONTROL, schema = @Schema(type = "string", example = "no-store")),
			content = @Content(schema = @Schema(implementation = ChatResponse.SentMessage.class)))
	@ApiResponse(responseCode = "400", description = "INVALID_REQUEST", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "401", description = "INVALID_ACCESS_TOKEN",
			headers = @Header(name = HttpHeaders.WWW_AUTHENTICATE, schema = @Schema(type = "string", example = "Bearer")),
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "404", description = "CHAT_ROOM_NOT_FOUND", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "409", description = "CHAT_MESSAGE_ID_CONFLICT 또는 CHAT_MESSAGE_DELETED",
			content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@ApiResponse(responseCode = "500", description = "예상하지 못한 서버 오류", content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
	@PostMapping(path = "/{roomId}/messages", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ChatResponse.SentMessage> sendMessage(
			@Parameter(hidden = true) @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization,
			@PathVariable("roomId") long roomId, @Valid @RequestBody ChatRequest.TextMessage request);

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
