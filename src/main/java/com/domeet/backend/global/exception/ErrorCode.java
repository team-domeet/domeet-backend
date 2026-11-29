package com.domeet.backend.global.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

	// Common
	INVALID_REQUEST(HttpStatus.BAD_REQUEST, "잘못된 요청입니다."),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류입니다."),

	// Auth
	SOCIAL_LOGIN_NOT_IMPLEMENTED(HttpStatus.NOT_IMPLEMENTED, "아직 지원하지 않는 로그인 경로입니다."),
	SOCIAL_LOGIN_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "소셜 로그인을 사용할 수 없습니다."),
	INVALID_SOCIAL_TOKEN(HttpStatus.UNAUTHORIZED, "소셜 인증 토큰이 유효하지 않습니다."),
	INVALID_SIGNUP_TOKEN(HttpStatus.UNAUTHORIZED, "가입 토큰이 유효하지 않습니다."),
	INVALID_TERMS_CONSENTS(HttpStatus.BAD_REQUEST, "필수 약관 목록 또는 버전이 일치하지 않습니다."),
	SIGNUP_STATE_CONFLICT(HttpStatus.CONFLICT, "현재 가입 단계에서 처리할 수 없습니다."),
	SIGNUP_TERMS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "약관 동의를 처리할 수 없습니다."),
	IDENTITY_VERIFICATION_ATTEMPT_NOT_FOUND(HttpStatus.NOT_FOUND, "본인인증 시도를 찾을 수 없습니다."),
	IDENTITY_VERIFICATION_ATTEMPT_EXPIRED(HttpStatus.CONFLICT, "본인인증 시도가 만료되었습니다."),
	IDENTITY_VERIFICATION_NOT_COMPLETED(HttpStatus.CONFLICT, "본인인증이 완료되지 않았습니다."),
	IDENTITY_VERIFICATION_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "본인인증을 처리할 수 없습니다."),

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
