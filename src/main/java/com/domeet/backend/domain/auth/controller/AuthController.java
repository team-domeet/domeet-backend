package com.domeet.backend.domain.auth.controller;

import com.domeet.backend.domain.auth.controller.docs.AuthApi;
import com.domeet.backend.domain.auth.dto.SignupRequiredResponse;
import com.domeet.backend.domain.auth.dto.SocialLoginRequest;
import com.domeet.backend.domain.auth.service.GoogleIdTokenVerifier;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.domain.auth.service.SocialLoginMemberLookup;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AuthController implements AuthApi {

	private final GoogleIdTokenVerifier googleIdTokenVerifier;
	private final SocialLoginMemberLookup memberLookup;
	private final SignupTokenIssuer signupTokenIssuer;

	public AuthController(GoogleIdTokenVerifier googleIdTokenVerifier, SocialLoginMemberLookup memberLookup,
			SignupTokenIssuer signupTokenIssuer) {
		this.googleIdTokenVerifier = googleIdTokenVerifier;
		this.memberLookup = memberLookup;
		this.signupTokenIssuer = signupTokenIssuer;
	}

	@Override
	public ResponseEntity<SignupRequiredResponse> login(SocialLoginRequest request) {
		if (request.provider() != SocialLoginRequest.Provider.GOOGLE) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED);
		}
		if (!googleIdTokenVerifier.isConfigured()) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
		String subject;
		try {
			subject = googleIdTokenVerifier.verify(request.idToken());
		} catch (BadJwtException exception) {
			throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN, exception);
		} catch (JwtException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE, exception);
		}
		try {
			if (memberLookup.findGoogleMember(subject).state() == SocialLoginMemberLookup.State.NO_LINKED_MEMBER) {
				return ResponseEntity.ok()
						.cacheControl(CacheControl.noStore())
						.body(new SignupRequiredResponse(signupTokenIssuer.issueForGoogle(subject)));
			}
		} catch (DataAccessException | JwtEncodingException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE, exception);
		}
		throw new CustomException(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED);
	}
}
