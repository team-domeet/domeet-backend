package com.domeet.backend.domain.notification.entity;

public enum NotificationType {
	SANCTION_ISSUED("계정 조치 안내", "계정 조치가 적용됐어요."),
	SANCTION_ENDED("계정 이용 정지 해제", "계정 이용 정지가 해제됐어요."),
	SANCTION_APPEAL_RESOLVED("이의제기 결과 안내", "이의제기 결과를 확인해 주세요."),
	CHAT_ROOM_CLOSED("매칭 채팅방이 종료됐어요", "공식 매칭 채팅방이 종료됐어요."),
	CHAT_REINVITED("채팅방에 다시 초대됐어요", "공식 매칭 채팅방에서 대화를 이어가 보세요."),
	CHAT_NEW_MESSAGE("새 메시지가 도착했어요", "채팅방에서 새 메시지를 확인해 보세요."),
	MATCH_GROUP_UPDATED("투표 중인 그룹 정보가 바뀌었어요", "그룹 상세에서 변경 내용을 확인해 주세요. 기존 투표와 마감 시간은 유지돼요."),
	MATCH_VOTING_STARTED("매칭 투표가 시작됐어요", "참여 신청이 접수됐어요. 투표 내용을 확인해 보세요."),
	MATCH_VOTING_REMINDER("매칭 투표 마감이 다가와요", "아직 투표하지 않았다면 마감 전에 참여해 보세요."),
	MATCH_SUCCEEDED("매칭이 성사됐어요", "공식 매칭 채팅방에서 대화를 시작해 보세요."),
	MATCH_FAILED("매칭이 성사되지 않았어요", "유효 투표 인원이 부족해 매칭이 종료됐어요."),
	MATCH_EXPIRED("매칭 투표 시간이 끝났어요", "마감 시간까지 매칭 조건을 충족하지 못했어요.");

	private final String title;
	private final String body;

	NotificationType(String title, String body) {
		this.title = title;
		this.body = body;
	}

	public String title() {
		return title;
	}

	public String body() {
		return body;
	}
}
