package com.domeet.backend.domain.notification.entity;

public enum MatchNotificationType {
	MATCH_SUCCEEDED("매칭이 성사됐어요", "공식 매칭 채팅방에서 대화를 시작해 보세요."),
	MATCH_FAILED("매칭이 성사되지 않았어요", "유효 투표 인원이 부족해 매칭이 종료됐어요."),
	MATCH_EXPIRED("매칭 투표 시간이 끝났어요", "마감 시간까지 매칭 조건을 충족하지 못했어요.");

	private final String title;
	private final String body;

	MatchNotificationType(String title, String body) {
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
