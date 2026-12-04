package com.domeet.backend.global.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(CustomException.class)
	public ResponseEntity<ErrorResponse> handleCustomException(CustomException exception) {
		ErrorCode errorCode = exception.getErrorCode();
		var response = ResponseEntity.status(errorCode.getStatus());
		if (errorCode == ErrorCode.INVALID_SIGNUP_TOKEN || errorCode == ErrorCode.INVALID_ACCESS_TOKEN) {
			response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
		}
		return response.body(ErrorResponse.from(errorCode));
	}

	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		if (status.is5xxServerError()) {
			log.error("MVC server exception type: {}", exception.getClass().getName());
		}
		return super.handleExceptionInternal(exception, httpError(status), headers, status, request);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpectedException(Exception exception) {
		ResponseStatus responseStatus = AnnotatedElementUtils.findMergedAnnotation(exception.getClass(), ResponseStatus.class);
		if (responseStatus != null) {
			return ResponseEntity.status(responseStatus.code()).body(httpError(responseStatus.code()));
		}
		log.error("Unexpected exception type: {}", exception.getClass().getName());
		return ResponseEntity.internalServerError().body(ErrorResponse.from(ErrorCode.INTERNAL_SERVER_ERROR));
	}

	private ErrorResponse httpError(HttpStatusCode status) {
		String message = status.is5xxServerError() ? "서버 내부 오류입니다." : "요청을 처리할 수 없습니다.";
		return new ErrorResponse("HTTP_" + status.value(), message);
	}
}
