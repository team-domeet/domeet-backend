package com.domeet.backend.domain.chat.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ChatResponse {
	@Schema(name = "ChatPushSettingsResponse")
	public record PushSettings(@Schema(description = "채팅방 푸시 음소거 여부") boolean pushMuted) {
	}

	@Schema(name = "ChatLeavePreview")
	public record LeavePreview(@Schema(description = "현재 참여 상태에서 퇴장하면 채팅방이 종료되는지 여부") boolean closesRoom) {
	}

	@Schema(name = "ChatMessageReportReceipt")
	public record ReportReceipt(long reportId, String status) {
	}
	@Schema(name = "ChatReinviteCandidate")
	public record ReinviteCandidate(
			@Schema(description = "재초대 요청에 사용할 회원 ID") long userId,
			@Schema(description = "공개 닉네임", nullable = true) String nickname,
			@Schema(description = "공개 사진 키", nullable = true) String profileImageKey) {
	}

	@Schema(name = "ChatMessageSync")
	public record MessageSync(
			@Schema(description = "오래된 순서의 누락 메시지") List<HistoryMessage> messages,
			@Schema(description = "후속 요청의 afterMessageId. 다음 페이지가 없으면 null", nullable = true) Long nextAfterMessageId,
			@Schema(description = "조회 대상 중 현재 참여 범위에 속한 삭제 메시지 ID") List<Long> deletedMessageIds) {
	}
	@Schema(name = "ChatMessageHistory")
	public record MessageHistory(
			@Schema(description = "최신순 텍스트 메시지") List<HistoryMessage> messages,
			@Schema(description = "이전 페이지 커서. 더 오래된 메시지가 없으면 null", nullable = true) String nextCursor,
			@Schema(description = "첫 기록 조회 당시의 첫 미읽음 메시지 ID", nullable = true) Long firstUnreadMessageId) {
	}

	@Schema(name = "ChatHistoryMessage")
	public record HistoryMessage(
			@Schema(description = "메시지 ID") long id,
			@Schema(description = "발신 회원 ID. 탈퇴한 작성자는 null", nullable = true) Long senderUserId,
			@Schema(description = "텍스트 메시지 본문") String content,
			@Schema(description = "메시지 전송 시각") Instant createdAt,
			@Schema(description = "발신자를 제외한 발송 당시 참여자 중 아직 읽지 않은 수", minimum = "0",
						requiredMode = Schema.RequiredMode.REQUIRED) long unreadParticipantCount,
			@Schema(description = "다운로드할 사진 수. 텍스트·삭제 메시지는 0") int imageCount,
			@Schema(description = "모두에게 삭제된 메시지 여부") boolean deleted,
			@Schema(description = "로그인 회원이 작성한 메시지인지 여부. 삭제 가능 기한과 무관", requiredMode = Schema.RequiredMode.REQUIRED)
			@JsonProperty("isMine") boolean isMine,
			@Schema(description = "조회 시점에 현재 참여 이력에서 모두에게 삭제할 수 있는지 여부") boolean canDelete,
			@Schema(description = "내가 차단한 발신자의 메시지 여부. true면 content는 빈 문자열, imageCount는 0") boolean senderBlocked) {
	}

	@Schema(name = "ChatPhotoMessageResponse")
	public record SentPhoto(long id, long roomId, UUID clientMessageId, int imageCount, Instant createdAt) {
	}
	@Schema(name = "ChatTextMessageResponse")
	public record SentMessage(
			@Schema(description = "메시지 ID") long id,
			@Schema(description = "채팅방 ID") long roomId,
			@Schema(description = "클라이언트 메시지 ID") UUID clientMessageId,
			@Schema(description = "텍스트 메시지 본문") String content,
			@Schema(description = "최초 전송 시각") Instant createdAt) {
	}
	private ChatResponse() {
	}

	@Schema(name = "ChatRoomSummary")
	public record RoomSummary(
			@Schema(description = "채팅방 ID") long roomId,
			@Schema(description = "방 종류", allowableValues = {"GROUP", "OFFICIAL"},
					requiredMode = Schema.RequiredMode.REQUIRED) String roomType,
			@Schema(description = "그룹 채팅의 그룹 ID", nullable = true) Long groupId,
			@Schema(description = "공식 매칭 채팅의 매칭 요청 ID", nullable = true) Long matchRequestId,
			@Schema(description = "그룹 이름") String groupName,
			@Schema(description = "그룹 사진 저장 키", nullable = true) String profileImageKey,
			@Schema(description = "현재 참여 구간에서 아직 읽지 않은 다른 회원의 메시지 수", minimum = "0",
					requiredMode = Schema.RequiredMode.REQUIRED) long unreadCount,
			@Schema(description = "현재 방에 참여 중인 활성 회원 수", minimum = "0",
					requiredMode = Schema.RequiredMode.REQUIRED) long participantCount,
			@Schema(description = "현재 참여자의 공개 프로필. 입장 시각순", requiredMode = Schema.RequiredMode.REQUIRED)
			List<RoomParticipant> participants,
			@Schema(description = "최근 메시지 미리보기. 내가 차단한 발신자이면 차단 안내 문구, 메시지가 없으면 null", nullable = true) String lastMessagePreview,
			@Schema(description = "조회 가능한 최근 메시지 전송 시각", nullable = true) Instant lastMessageAt) {
	}

	@Schema(name = "ChatRoomParticipant")
	public record RoomParticipant(
			@Schema(description = "공개 닉네임", nullable = true) String nickname,
			@Schema(description = "공개 프로필 사진 키", nullable = true) String profileImageKey) {
	}
}
