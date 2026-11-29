package com.domeet.backend.domain.auth.controller;

import com.domeet.backend.domain.auth.controller.docs.SignupIdentityVerificationApi;
import com.domeet.backend.domain.auth.dto.IdentityVerificationConfirmResponse;
import com.domeet.backend.domain.auth.dto.IdentityVerificationStartResponse;
import com.domeet.backend.domain.auth.service.SignupIdentityVerificationService;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedGoogleToken;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SignupIdentityVerificationController implements SignupIdentityVerificationApi {

	private final SignupTokenIssuer tokens;
	private final SignupIdentityVerificationService service;

	public SignupIdentityVerificationController(SignupTokenIssuer tokens, SignupIdentityVerificationService service) {
		this.tokens = tokens;
		this.service = service;
	}

	@Override
	public ResponseEntity<IdentityVerificationStartResponse> start(String authorization) {
		try {
			return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
					.body(service.start(verifyToken(authorization)));
		} catch (DataAccessException | JwtEncodingException exception) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE, exception);
		}
	}

	@Override
	public ResponseEntity<IdentityVerificationConfirmResponse> confirm(UUID id, String authorization) {
		try {
			return ResponseEntity.ok().cacheControl(CacheControl.noStore())
					.body(service.confirm(verifyToken(authorization), id));
		} catch (DataAccessException | JwtEncodingException exception) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE, exception);
		}
	}

	private VerifiedGoogleToken verifyToken(String authorization) {
		if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN);
		}
		try {
			return tokens.verifyGoogleToken(authorization.substring(7));
		} catch (BadJwtException exception) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN, exception);
		}
	}
}
