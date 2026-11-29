package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.dto.AuthRequest.SocialLogin;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationStart;
import com.domeet.backend.domain.auth.dto.AuthResponse.SignupProgress;
import com.domeet.backend.domain.auth.dto.AuthResponse.SignupRequired;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.oauth.google.GoogleIdTokenVerifier;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedGoogleToken;
import com.domeet.backend.domain.terms.dto.TermsRequest.Consent;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

@Service
public class AuthService {

	private final GoogleIdTokenVerifier google;
	private final SocialLoginUserLookup users;
	private final SignupTokenIssuer tokens;
	private final SignupService signup;
	private final SignupIdentityVerificationService identity;
	private final boolean draftTermsEnabled;

	public AuthService(GoogleIdTokenVerifier google, SocialLoginUserLookup users, SignupTokenIssuer tokens,
			SignupService signup, SignupIdentityVerificationService identity,
			@Value("${DOMEET_DRAFT_TERMS_ENABLED:false}") boolean draftTermsEnabled) {
		this.google = google;
		this.users = users;
		this.tokens = tokens;
		this.signup = signup;
		this.identity = identity;
		this.draftTermsEnabled = draftTermsEnabled;
	}

	public SignupRequired login(SocialLogin request) {
		if (request.provider() != SocialProvider.GOOGLE) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED);
		}
		if (!google.isConfigured()) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
		String subject;
		try {
			subject = google.verify(request.idToken());
		} catch (BadJwtException exception) {
			throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN, exception);
		} catch (JwtException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE, exception);
		}
		try {
			if (users.findGoogleUser(subject).state() == SocialLoginUserLookup.State.NO_LINKED_USER) {
				return new SignupRequired(tokens.issueForGoogle(subject));
			}
		} catch (DataAccessException | JwtEncodingException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE, exception);
		}
		throw new CustomException(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED);
	}

	public SignupProgress consent(String authorization, Consent request) {
		if (!draftTermsEnabled) {
			throw new CustomException(ErrorCode.SIGNUP_TERMS_UNAVAILABLE);
		}
		try {
			String subject = verifySignupToken(authorization).subject();
			return switch (signup.consentForGoogle(subject, request.consents())) {
				case ACCEPTED -> new SignupProgress("IDENTITY_VERIFICATION");
				case INVALID_CONSENTS -> throw new CustomException(ErrorCode.INVALID_TERMS_CONSENTS);
				case CONFLICT -> throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
			};
		} catch (JwtEncodingException | DataAccessException | TransactionException exception) {
			throw new CustomException(ErrorCode.SIGNUP_TERMS_UNAVAILABLE, exception);
		}
	}

	public IdentityVerificationStart startIdentityVerification(String authorization) {
		try {
			return identity.start(verifySignupToken(authorization));
		} catch (DataAccessException | JwtEncodingException exception) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE, exception);
		}
	}

	public IdentityVerificationConfirm confirmIdentityVerification(UUID id, String authorization) {
		try {
			return identity.confirm(verifySignupToken(authorization), id);
		} catch (DataAccessException | JwtEncodingException exception) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE, exception);
		}
	}

	private VerifiedGoogleToken verifySignupToken(String authorization) {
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
