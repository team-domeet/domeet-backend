package com.domeet.backend.global.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
	ADMIN_ACCESS_FORBIDDEN(HttpStatus.FORBIDDEN, "운영자 권한이 필요합니다."),
	ACCOUNT_TEMPORARILY_RESTRICTED(HttpStatus.FORBIDDEN, "안전 관련 사항을 확인하고 있어요."),
	ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "계정 이용이 정지되었습니다."),
	SUSPENSION_ALREADY_ACTIVE(HttpStatus.CONFLICT, "이미 정지 중인 계정입니다."),
	PERMANENT_SANCTION_GROUP_CONFLICT(HttpStatus.CONFLICT, "그룹장 승계 상태를 확인한 뒤 다시 시도해 주세요."),
	SUSPENSION_NOT_FOUND(HttpStatus.NOT_FOUND, "해제할 수 있는 정지를 찾을 수 없습니다."),
	SANCTION_APPEAL_NOT_ELIGIBLE(HttpStatus.CONFLICT, "현재 이 제재에 이의제기할 수 없습니다."),
	SANCTION_APPEAL_ALREADY_SUBMITTED(HttpStatus.CONFLICT, "이미 이의제기를 접수했습니다."),
	SANCTION_APPEAL_NOT_FOUND(HttpStatus.NOT_FOUND, "이의제기를 찾을 수 없습니다."),
	SANCTION_APPEAL_IDENTITY_MISMATCH(HttpStatus.FORBIDDEN, "이의제기 제출자의 본인확인이 일치하지 않습니다."),
	SANCTION_APPEAL_REVIEW_FORBIDDEN(HttpStatus.FORBIDDEN, "이 이의제기를 심사할 권한이 없습니다."),
	SANCTION_APPEAL_REVIEW_CONFLICT(HttpStatus.CONFLICT, "현재 재심사 상태에서 처리할 수 없습니다."),
	REPORT_SANCTION_TARGET_UNAVAILABLE(HttpStatus.CONFLICT, "신고에서 제재할 활성 사용자를 확인할 수 없습니다."),
	TEMP_RESTRICTION_ALREADY_ACTIVE(HttpStatus.CONFLICT, "이미 임시 이용 제한 중입니다."),
	TEMP_RESTRICTION_NOT_FOUND(HttpStatus.NOT_FOUND, "해제할 수 있는 임시 이용 제한을 찾을 수 없습니다."),
	REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "신고를 찾을 수 없습니다."),
	REPORT_EVIDENCE_NOT_FOUND(HttpStatus.NOT_FOUND, "신고 증거를 찾을 수 없습니다."),
	REPORT_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "신고 대상을 찾을 수 없습니다."),
	REPORT_PHOTO_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "신고 대상 사진을 보존할 수 없습니다."),
	REPORT_REVIEW_STATE_CONFLICT(HttpStatus.CONFLICT, "현재 신고 상태에서 처리할 수 없습니다."),
	REPORT_RETENTION_NOT_EXTENDED(HttpStatus.CONFLICT, "새 만료 시각까지 연장할 수 있는 증거가 없습니다."),
	USER_BLOCK_SELF_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "자기 자신은 차단할 수 없습니다."),
	USER_BLOCK_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "차단할 회원을 찾을 수 없습니다."),

	// Common
	SIGNUP_PHOTO_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "가입 사진 저장소를 사용할 수 없습니다."),
	SIGNUP_COMPLETION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "가입을 완료할 수 없습니다. 잠시 후 다시 시도해 주세요."),
	REGION_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 위치 또는 코드에 맞는 지역을 찾을 수 없습니다."),
	INVALID_REQUEST(HttpStatus.BAD_REQUEST, "잘못된 요청입니다."),
	NICKNAME_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "사용할 수 없는 닉네임입니다."),
	PROFILE_SIGNUP_REQUIRED(HttpStatus.FORBIDDEN, "회원가입을 완료해 주세요."),
	USER_PROFILE_NOT_FOUND(HttpStatus.NOT_FOUND, "프로필을 찾을 수 없습니다."),
	PROFILE_PHOTO_NOT_FOUND(HttpStatus.NOT_FOUND, "프로필 사진을 찾을 수 없습니다."),
	PROFILE_PHOTO_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "프로필 사진을 조회할 수 없습니다."),
	CHAT_ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "채팅방을 찾을 수 없습니다."),
	REPORT_ALREADY_RECEIVED(HttpStatus.CONFLICT, "이미 접수된 신고입니다."),
	NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "알림을 찾을 수 없습니다."),
	CHAT_ROOM_LEAVE_UNSUPPORTED(HttpStatus.CONFLICT, "우리 그룹 채팅방에서는 별도로 나갈 수 없습니다."),
	CHAT_ROOM_LEAVE_STATE_CHANGED(HttpStatus.CONFLICT, "채팅 참여 상태가 바뀌었습니다. 퇴장 결과를 다시 확인해 주세요."),
	CHAT_REINVITE_FORBIDDEN(HttpStatus.FORBIDDEN, "이 채팅방에 다시 초대할 수 없습니다."),
	CHAT_MESSAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "메시지를 찾을 수 없습니다."),
	CHAT_MESSAGE_DELETE_FORBIDDEN(HttpStatus.FORBIDDEN, "자신이 보낸 메시지만 삭제할 수 있습니다."),
	CHAT_MESSAGE_DELETE_EXPIRED(HttpStatus.CONFLICT, "메시지를 삭제할 수 있는 시간이 지났습니다."),
	CHAT_MESSAGE_DELETED(HttpStatus.CONFLICT, "이미 삭제된 메시지입니다."),
	CHAT_MESSAGE_ID_CONFLICT(HttpStatus.CONFLICT, "이미 다른 메시지에 사용한 요청 ID입니다."),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류입니다."),

	// Auth
	SOCIAL_LOGIN_NOT_IMPLEMENTED(HttpStatus.NOT_IMPLEMENTED, "아직 지원하지 않는 로그인 경로입니다."),
	SOCIAL_LOGIN_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "소셜 로그인을 사용할 수 없습니다."),
	SOCIAL_UNLINK_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "소셜 계정 연결 해제를 완료하지 못했습니다. 다시 시도해 주세요."),
	INVALID_SOCIAL_TOKEN(HttpStatus.UNAUTHORIZED, "소셜 인증 토큰이 유효하지 않습니다."),
	SOCIAL_REAUTHENTICATION_MISMATCH(HttpStatus.FORBIDDEN, "현재 회원에게 연결된 소셜 계정으로 다시 인증해 주세요."),
	SOCIAL_ACCOUNT_LINK_CONFLICT(HttpStatus.CONFLICT, "연결할 수 없는 소셜 계정입니다."),
	INVALID_ACCESS_TOKEN(HttpStatus.UNAUTHORIZED, "액세스 토큰 또는 로그인 세션이 유효하지 않습니다."),
	LOGOUT_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "로그아웃을 처리할 수 없습니다."),
	INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "로그인 세션을 갱신할 수 없습니다. 다시 로그인해 주세요."),
	TOKEN_REFRESH_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "토큰 갱신을 사용할 수 없습니다."),
	INVALID_SIGNUP_TOKEN(HttpStatus.UNAUTHORIZED, "가입 토큰이 유효하지 않습니다."),
	INVALID_TERMS_CONSENTS(HttpStatus.BAD_REQUEST, "필수 약관 목록 또는 버전이 일치하지 않습니다."),
	SIGNUP_STATE_CONFLICT(HttpStatus.CONFLICT, "현재 가입 단계에서 처리할 수 없습니다."),
	SIGNUP_TERMS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "약관 동의를 처리할 수 없습니다."),
	WITHDRAWAL_ACCOUNT_UNAVAILABLE(HttpStatus.CONFLICT, "본인인증 정보로 탈퇴할 수 있는 계정을 확인하지 못했습니다."),
	IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND(HttpStatus.NOT_FOUND, "본인인증 시도를 찾을 수 없습니다."),
	IDENTITY_VERIFICATION_ATTEMPT_EXPIRED(HttpStatus.CONFLICT, "본인인증 시도가 만료되었습니다."),
	IDENTITY_VERIFICATION_NOT_COMPLETED(HttpStatus.CONFLICT, "본인인증이 완료되지 않았습니다."),
	IDENTITY_VERIFICATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "본인인증을 처리할 수 없습니다."),

	IDENTITY_BIRTH_DATE_INVALID(HttpStatus.UNPROCESSABLE_CONTENT, "본인인증에서 생년월일을 확인할 수 없습니다."),
	SIGNUP_AGE_NOT_ELIGIBLE(HttpStatus.UNPROCESSABLE_CONTENT, "만 19세부터 가입할 수 있습니다."),
	IDENTITY_CI_MISSING(HttpStatus.UNPROCESSABLE_CONTENT, "중복 가입을 확인할 수 없습니다. 다른 인증 수단으로 다시 시도해 주세요."),
	SIGNUP_IDENTITY_DUPLICATE(HttpStatus.CONFLICT, "이미 가입한 계정이 있습니다. 기존 계정으로 로그인해 주세요."),

	// Group
	GROUP_NOT_FOUND(HttpStatus.NOT_FOUND, "그룹을 찾을 수 없습니다."),
	GROUP_UPDATE_FORBIDDEN(HttpStatus.FORBIDDEN, "그룹 정보를 수정할 그룹장 권한이 필요합니다."),
	GROUP_CREATION_REQUEST_CONFLICT(HttpStatus.CONFLICT, "이미 다른 그룹 생성 요청에 사용된 키입니다."),
	GROUP_MEMBERSHIP_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "소속 그룹은 최대 5개입니다."),
	GROUP_LEADERSHIP_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "그룹장은 최대 3개 그룹에서 맡을 수 있습니다."),
	GROUP_CREATION_FORBIDDEN(HttpStatus.FORBIDDEN, "그룹을 생성할 수 없는 회원입니다."),
	GROUP_INTEGRATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "그룹 기능에 필요한 연동을 사용할 수 없습니다."),
	GROUP_INVITATION_NOT_FOUND(HttpStatus.NOT_FOUND, "그룹 초대를 찾을 수 없습니다."),
	GROUP_INVITATION_EXPIRED(HttpStatus.GONE, "그룹 초대 링크가 만료되었습니다."),
	GROUP_INVITATION_ALREADY_USED(HttpStatus.CONFLICT, "이미 사용한 그룹 초대 링크입니다."),
	GROUP_INVITATION_REISSUE_REQUIRED(HttpStatus.CONFLICT, "그룹에서 나간 뒤 발급된 새 초대 링크가 필요합니다."),
	GROUP_ALREADY_MEMBER(HttpStatus.CONFLICT, "이미 그룹에 가입되어 있습니다."),
	GROUP_FULL(HttpStatus.CONFLICT, "그룹 정원이 가득 찼습니다."),
	GROUP_JOIN_FORBIDDEN(HttpStatus.FORBIDDEN, "그룹에 가입할 수 없는 회원입니다."),
	GROUP_INVITATION_ISSUE_FORBIDDEN(HttpStatus.FORBIDDEN, "그룹장 권한이 필요합니다."),
	GROUP_LEADER_DELEGATION_REQUIRED(HttpStatus.CONFLICT, "그룹장은 그룹장 권한을 위임한 뒤 탈퇴할 수 있습니다."),
	GROUP_DELEGATION_TARGET_ONLY(HttpStatus.FORBIDDEN, "지정된 그룹원만 그룹장 위임 요청을 처리할 수 있습니다."),
	GROUP_DELEGATION_NOT_FOUND(HttpStatus.NOT_FOUND, "그룹장 위임 요청을 찾을 수 없습니다."),
	GROUP_DELEGATION_CONFLICT(HttpStatus.CONFLICT, "현재 상태에서는 그룹장 위임 요청을 처리할 수 없습니다."),
	INVALID_GROUP_REGION(HttpStatus.BAD_REQUEST, "활성 동 단위 지역을 선택해 주세요."),
	INVALID_GROUP_INTERESTS(HttpStatus.BAD_REQUEST, "활성 관심사를 선택해 주세요."),
	INVALID_GROUP_PHOTO(HttpStatus.BAD_REQUEST, "사용할 수 없는 그룹 사진입니다."),
	GROUP_PHOTO_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "그룹 사진을 저장할 수 없습니다."),

	// Discover
	FAVORITE_GROUP_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "관심 그룹은 최대 100개까지 등록할 수 있습니다."),

	// Matching
	MATCH_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "신청할 그룹을 찾을 수 없습니다."),
	MATCH_REQUEST_FORBIDDEN(HttpStatus.FORBIDDEN, "해당 그룹에서 참여 신청을 할 수 없습니다."),
	MATCH_REQUEST_GROUP_NOT_AVAILABLE(HttpStatus.CONFLICT, "참여 신청할 수 있는 내 그룹이 없습니다."),
	MATCH_REQUEST_SELF_CONFLICT(HttpStatus.CONFLICT, "내 그룹에는 참여 신청할 수 없습니다."),
	MATCH_VOTERS_TOO_FEW(HttpStatus.CONFLICT, "양쪽 그룹에 유효 투표자가 각각 2명 이상이어야 합니다."),
	MATCH_GROUP_ACTIVE_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "그룹당 진행 중인 매칭은 최대 5건까지 가능합니다."),
	MATCH_PAIR_ALREADY_IN_PROGRESS(HttpStatus.CONFLICT, "두 그룹 간 진행 중인 매칭 신청이 있습니다."),
	MATCH_REAPPLICATION_COOLDOWN(HttpStatus.CONFLICT, "이전 투표 종료 후 7일이 지나야 다시 신청할 수 있습니다."),
	MATCH_REQUEST_NOT_FOUND(HttpStatus.NOT_FOUND, "매칭 요청을 찾을 수 없습니다."),
	MATCH_VOTE_FORBIDDEN(HttpStatus.FORBIDDEN, "현재 이 투표에 참여할 수 없습니다."),
	MATCH_VOTE_CLOSED(HttpStatus.CONFLICT, "투표가 종료되었거나 마감되었습니다."),

	// Terms
	TERMS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "약관 정보를 사용할 수 없습니다.");

	private final HttpStatus status;
	private final String message;

	ErrorCode(HttpStatus status, String message) {
		this.status = status;
		this.message = message;
	}

	public HttpStatus getStatus() {
		return status;
	}

	public String getMessage() {
		return message;
	}
}
