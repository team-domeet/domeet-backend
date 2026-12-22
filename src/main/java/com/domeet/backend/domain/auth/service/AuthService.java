package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.client.oauth.OAuthClientFactory;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.dto.AuthRequest;
import com.domeet.backend.domain.auth.dto.AuthResponse;
import com.domeet.backend.domain.auth.dto.AuthRequest.Consent;
import com.domeet.backend.domain.auth.dto.AuthRequest.SocialLogin;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationConfirm;
import com.domeet.backend.domain.auth.dto.AuthResponse.IdentityVerificationStart;
import com.domeet.backend.domain.auth.dto.AuthResponse.SignupProgress;
import com.domeet.backend.domain.auth.dto.AuthResponse.SignupRequired;
import com.domeet.backend.domain.auth.dto.AuthResponse.LoggedIn;
import com.domeet.backend.domain.auth.dto.AuthResponse.LoginResult;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer.VerifiedSignupToken;
import com.domeet.backend.domain.terms.service.TermsService.Term;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.domain.user.service.ProfileAccess;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.UUID;
import org.springframework.dao.DataAccessException;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AuthService implements ProfileAccess {

	private final OAuthClientFactory oauthClients;
	private final SocialLoginUserLookup users;
	private final SignupTokenIssuer tokens;
	private final SignupService signup;
	private final IdentityVerificationService identity;
	private final TermsService terms;
	private final LoginSessionService sessions;
	private final SocialLoginAttemptService loginAttempts;
	private final TransactionTemplate authTransaction;

	public AuthService(OAuthClientFactory oauthClients, SocialLoginUserLookup users, SignupTokenIssuer tokens,
			SignupService signup, IdentityVerificationService identity,
			TermsService terms, LoginSessionService sessions, SocialLoginAttemptService loginAttempts,
			PlatformTransactionManager transactionManager) {
		this.oauthClients = oauthClients;
		this.users = users;
		this.tokens = tokens;
		this.signup = signup;
		this.identity = identity;
		this.terms = terms;
		this.sessions = sessions;
		this.loginAttempts = loginAttempts;
		this.authTransaction = new TransactionTemplate(transactionManager);
	}

	public LoginResult login(SocialLogin request) {
		var client = oauthClients.getClient(request.provider());
		if (!client.isConfigured()) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
		var provider = request.provider();
		if (provider == SocialProvider.KAKAO && request.attemptId() == null) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var verified = client.authenticate(request.idToken());
		try {
			if (provider == SocialProvider.KAKAO) {
				return authTransaction.execute(status -> {
					loginAttempts.consume(request.attemptId(), provider, verified.nonce());
					return completeLogin(provider, verified.providerUserId());
				});
			}
			return completeLogin(provider, verified.providerUserId());
		} catch (DataAccessException | JwtEncodingException | TransactionException exception) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE, exception);
		}
	}

	private LoginResult completeLogin(SocialProvider provider, String subject) {
		var linked = users.findUser(provider, subject);
		if (linked.state() == SocialLoginUserLookup.State.EXISTING_USER) {
			var issued = sessions.issue(linked.userId());
			return new LoggedIn("LOGGED_IN", issued.accessToken(), issued.refreshToken(), issued.accessTokenExpiresIn());
		}
		if (linked.state() == SocialLoginUserLookup.State.SIGNUP_INCOMPLETE) {
			var step = signup.resumeStep(linked.userId());
			if (step.isPresent()) {
				return new SignupRequired("SIGNUP_REQUIRED", tokens.issue(provider, subject), step.get().name());
			}
			if (signup.canRestart(linked.userId())) {
				return new SignupRequired(tokens.issue(provider, subject));
			}
		}
		if (linked.state() == SocialLoginUserLookup.State.NO_LINKED_USER) {
			return new SignupRequired(tokens.issue(provider, subject));
		}
		throw new CustomException(ErrorCode.SOCIAL_LOGIN_NOT_IMPLEMENTED);
	}

	public void logout(String authorization) {
		try {
			sessions.logout(authorization);
		} catch (DataAccessException | JwtEncodingException | TransactionException exception) {
			throw new CustomException(ErrorCode.LOGOUT_UNAVAILABLE, exception);
		}
	}

	public void logoutAll(String authorization) {
		try {
			sessions.logoutAll(authorization);
		} catch (DataAccessException | TransactionException exception) {
			throw new CustomException(ErrorCode.LOGOUT_UNAVAILABLE, exception);
		}
	}

	@Override
	public long requireProfileMember(String authorization) {
		try {
			return sessions.requireActiveMember(authorization);
		} catch (CustomException exception) {
			if (exception.getErrorCode() == ErrorCode.INVALID_ACCESS_TOKEN && isIncompleteSignup(authorization)) {
				throw new CustomException(ErrorCode.PROFILE_SIGNUP_REQUIRED);
			}
			throw exception;
		}
	}

	private boolean isIncompleteSignup(String authorization) {
		if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
			return false;
		}
		try {
			var token = tokens.verify(authorization.substring(7));
			var result = users.findUser(token.provider(), token.subject());
			return result.state() == SocialLoginUserLookup.State.SIGNUP_INCOMPLETE
					|| result.state() == SocialLoginUserLookup.State.NO_LINKED_USER;
		} catch (BadJwtException | JwtEncodingException exception) {
			return false;
		}
	}

	public AuthResponse.RefreshedTokens refresh(AuthRequest.Refresh request) {
		try {
			var issued = sessions.refresh(request.refreshToken());
			return new AuthResponse.RefreshedTokens(issued.accessToken(), issued.refreshToken(), issued.accessTokenExpiresIn());
		} catch (DataAccessException | JwtEncodingException | TransactionException exception) {
			throw new CustomException(ErrorCode.TOKEN_REFRESH_UNAVAILABLE, exception);
		}
	}

	public SignupProgress consent(String authorization, Consent request) {
		if (!terms.isAvailable()) {
			throw new CustomException(ErrorCode.SIGNUP_TERMS_UNAVAILABLE);
		}
		try {
			var token = verifySignupToken(authorization);
			var consents = request.consents().stream()
					.map(item -> new Term(item.id(), item.version())).toList();
			return switch (signup.consent(token.provider(), token.subject(), consents)) {
				case ACCEPTED -> {
					if (terms.isDraft()) {
						yield new SignupProgress("IDENTITY_VERIFICATION");
					}
					var linked = users.findUser(token.provider(), token.subject());
					var step = signup.resumeStep(linked.userId()).orElseThrow(() -> new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT));
					yield new SignupProgress(step.name());
				}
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
		} catch (DataAccessException | JwtEncodingException | TransactionException exception) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE, exception);
		}
	}

	public IdentityVerificationConfirm confirmIdentityVerification(UUID id, String authorization) {
		try {
			return identity.confirm(verifySignupToken(authorization), id);
		} catch (DataAccessException | JwtEncodingException | TransactionException exception) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE, exception);
		}
	}

	public AuthResponse.SignupPhoto uploadPhoto(String authorization, MultipartFile photo) {
		return new AuthResponse.SignupPhoto(signup.uploadPhoto(verifySignupToken(authorization), photo));
	}

	public AuthResponse.ProfileSaved saveProfile(String authorization, AuthRequest.ProfileDraft draft) {
		String nickname = draft.nickname().strip();
		if (nickname.codePointCount(0, nickname.length()) < 2) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		signup.saveProfile(verifySignupToken(authorization), new SignupService.ProfileDraft(
				draft.photoId(), nickname, draft.gender().name(), draft.regionCode(), draft.bio()));
		return new AuthResponse.ProfileSaved("INTERESTS");
	}

	public AuthResponse.SignupCompleted completeSignup(String authorization, AuthRequest.CompleteSignup request) {
		try {
			var token = verifySignupToken(authorization);
			return authTransaction.execute(status -> {
				var completedUser = signup.complete(token, request.interestIds());
				if (!Boolean.TRUE.equals(request.issueSession()) || completedUser.isEmpty()) {
					return new AuthResponse.SignupCompleted("SIGNUP_COMPLETED");
				}
				var issued = sessions.issue(completedUser.getAsLong());
				return new AuthResponse.SignupCompleted("SIGNUP_COMPLETED", issued.accessToken(),
						issued.refreshToken(), issued.accessTokenExpiresIn());
			});
		} catch (DataAccessException | JwtEncodingException | TransactionException exception) {
			throw new CustomException(ErrorCode.SIGNUP_COMPLETION_UNAVAILABLE, exception);
		}
	}

	private VerifiedSignupToken verifySignupToken(String authorization) {
		if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN);
		}
		try {
			return tokens.verify(authorization.substring(7));
		} catch (BadJwtException exception) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN, exception);
		}
	}
}
