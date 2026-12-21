package com.domeet.backend.global.exception;

public class CustomException extends RuntimeException {

	private final ErrorCode errorCode;

	public CustomException(ErrorCode errorCode) {
		this(errorCode, null);
	}

	public CustomException(ErrorCode errorCode, Throwable cause) {
		this(errorCode, errorCode.getMessage(), cause);
	}

	public CustomException(ErrorCode errorCode, String safeMessage, Throwable cause) {
		super(safeMessage, cause);
		this.errorCode = errorCode;
	}

	public ErrorCode getErrorCode() {
		return errorCode;
	}
}
