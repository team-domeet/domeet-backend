package com.domeet.backend.domain.user.controller;

import com.domeet.backend.domain.user.controller.docs.WebWithdrawalApi;
import com.domeet.backend.domain.user.dto.WebWithdrawalResponse.Start;
import com.domeet.backend.domain.user.dto.WebWithdrawalResponse.Verified;
import com.domeet.backend.domain.user.service.WebWithdrawalService;
import com.domeet.backend.domain.user.service.WebWithdrawalService.Approval;
import com.domeet.backend.domain.user.service.WebWithdrawalService.Attempt;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WebWithdrawalController implements WebWithdrawalApi {
	private static final String STATE = WebWithdrawalController.class.getName();
	private final WebWithdrawalService service;

	public WebWithdrawalController(WebWithdrawalService service) {
		this.service = service;
	}

	@Override
	public ResponseEntity<Start> start(String step, HttpServletRequest request) {
		if (!"start".equals(step)) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var attempt = service.start();
		var channel = attempt.channel();
		var session = request.getSession();
		request.changeSessionId();
		session.setMaxInactiveInterval(900);
		session.setAttribute(STATE, attempt);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new Start(channel.storeId(), channel.channelKey(), attempt.id(), attempt.token()));
	}

	@Override
	public ResponseEntity<Verified> verify(String token, HttpServletRequest request) {
		HttpSession session = requireSession(request);
		if (!(session.getAttribute(STATE) instanceof Attempt attempt) || !attempt.token().toString().equals(token)) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var approval = service.verify(attempt);
		synchronized (session) {
			if (session.getAttribute(STATE) != attempt) {
				throw new CustomException(ErrorCode.INVALID_REQUEST);
			}
			session.setAttribute(STATE, approval);
		}
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Verified(approval.token()));
	}

	@Override
	public ResponseEntity<Void> confirm(String token, HttpServletRequest request) {
		HttpSession session = requireSession(request);
		Approval approval;
		synchronized (session) {
			if (!(session.getAttribute(STATE) instanceof Approval current) || !current.token().toString().equals(token)) {
				throw new CustomException(ErrorCode.INVALID_REQUEST);
			}
			approval = current;
			session.removeAttribute(STATE);
		}
		service.complete(approval);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	private HttpSession requireSession(HttpServletRequest request) {
		var session = request.getSession(false);
		if (session == null) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_EXPIRED);
		}
		return session;
	}
}
