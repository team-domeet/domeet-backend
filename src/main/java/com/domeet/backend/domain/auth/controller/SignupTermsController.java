package com.domeet.backend.domain.auth.controller;

import com.domeet.backend.domain.auth.controller.docs.SignupTermsApi;
import com.domeet.backend.domain.auth.dto.SignupTermsRequest;
import com.domeet.backend.domain.auth.service.SignupTermsService;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SignupTermsController implements SignupTermsApi {

	private final SignupTokenIssuer signupTokens;
	private final SignupTermsService signupTerms;
	private final boolean draftTermsEnabled;

	public SignupTermsController(SignupTokenIssuer signupTokens, SignupTermsService signupTerms,
			@Value("${DOMEET_DRAFT_TERMS_ENABLED:false}") boolean draftTermsEnabled) {
		this.signupTokens = signupTokens;
		this.signupTerms = signupTerms;
		this.draftTermsEnabled = draftTermsEnabled;
	}

	@Override
	public ResponseEntity<Map<String, String>> consent(String authorization, SignupTermsRequest request) {
		if (!draftTermsEnabled) {
			throw new CustomException(ErrorCode.SIGNUP_TERMS_UNAVAILABLE);
		}
		if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN);
		}
		try {
			String subject = signupTokens.verifyGoogleSubject(authorization.substring(7));
			return switch (signupTerms.consentForGoogle(subject, request.consents())) {
				case ACCEPTED -> ResponseEntity.ok(Map.of("nextStep", "IDENTITY_VERIFICATION"));
				case INVALID_CONSENTS -> throw new CustomException(ErrorCode.INVALID_TERMS_CONSENTS);
				case CONFLICT -> throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
			};
		} catch (BadJwtException exception) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN, exception);
		} catch (JwtEncodingException | DataAccessException | TransactionException exception) {
			throw new CustomException(ErrorCode.SIGNUP_TERMS_UNAVAILABLE, exception);
		}
	}
}
