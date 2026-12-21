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
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(CustomException.class)
	public ResponseEntity<ErrorResponse> handleCustomException(CustomException exception, HttpServletRequest request) {
		ErrorCode errorCode = exception.getErrorCode();
		var response = ResponseEntity.status(errorCode.getStatus());
		if (errorCode == ErrorCode.INVALID_SIGNUP_TOKEN || errorCode == ErrorCode.INVALID_ACCESS_TOKEN) {
			response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
		}
		if (errorCode == ErrorCode.SIGNUP_IDENTITY_DUPLICATE) {
			response.header(HttpHeaders.CACHE_CONTROL, "no-store");
		}
		addInvitationHeaders(response, invitationPath(request));
		return response.body(new ErrorResponse(errorCode.name(), exception.getMessage()));
	}

	@Override
	protected ResponseEntity<Object> handleExceptionInternal(Exception exception, Object body, HttpHeaders headers,
			HttpStatusCode status, WebRequest request) {
		if (status.is5xxServerError()) {
			log.error("MVC server exception type: {}", exception.getClass().getName());
		}
		HttpHeaders responseHeaders = headers;
		if (request instanceof ServletWebRequest servletRequest && isInvitationEndpoint(invitationPath(servletRequest.getRequest()))) {
			responseHeaders = new HttpHeaders();
			responseHeaders.putAll(headers);
			responseHeaders.set(HttpHeaders.CACHE_CONTROL, "no-store");
			responseHeaders.set("Referrer-Policy", "no-referrer");
		}
		return super.handleExceptionInternal(exception, httpError(status), responseHeaders, status, request);
	}

	@ExceptionHandler(Exception.class)
	public ResponseEntity<ErrorResponse> handleUnexpectedException(Exception exception, HttpServletRequest request) {
		ResponseStatus responseStatus = AnnotatedElementUtils.findMergedAnnotation(exception.getClass(), ResponseStatus.class);
		if (responseStatus != null) {
			return ResponseEntity.status(responseStatus.code()).body(httpError(responseStatus.code()));
		}
		log.error("Unexpected exception type: {}", exception.getClass().getName());
		var response = ResponseEntity.internalServerError();
		addInvitationHeaders(response, invitationPath(request));
		return response.body(ErrorResponse.from(ErrorCode.INTERNAL_SERVER_ERROR));
	}

	private void addInvitationHeaders(ResponseEntity.BodyBuilder response, String path) {
		if (isInvitationEndpoint(path)) {
			response.header(HttpHeaders.CACHE_CONTROL, "no-store").header("Referrer-Policy", "no-referrer");
		}
	}

	private boolean isInvitationEndpoint(String path) {
		return path.startsWith("/api/v1/group-invitations/") || path.matches("/api/v1/groups/[^/]+/invitations");
	}

	private String invitationPath(HttpServletRequest request) {
		return request.getRequestURI().substring(request.getContextPath().length());
	}

	private ErrorResponse httpError(HttpStatusCode status) {
		String message = status.is5xxServerError() ? "서버 내부 오류입니다." : "요청을 처리할 수 없습니다.";
		return new ErrorResponse("HTTP_" + status.value(), message);
	}
}
