package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.client.oauth.OAuthClientFactory;
import com.domeet.backend.domain.auth.client.oauth.OAuthUserInfo;
import com.domeet.backend.domain.auth.entity.SocialAccount;
import com.domeet.backend.domain.auth.entity.SocialLoginAttempt.Purpose;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.repository.SignupProgressRepository;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class SocialAccountLinkService {
	private final SocialAccountRepository accounts;
	private final SignupProgressRepository signupLocks;
	private final LoginSessionService sessions;
	private final SocialLoginAttemptService attempts;
	private final OAuthClientFactory clients;
	private final TransactionTemplate transactions;

	public SocialAccountLinkService(SocialAccountRepository accounts, SignupProgressRepository signupLocks,
			LoginSessionService sessions, SocialLoginAttemptService attempts, OAuthClientFactory clients,
			PlatformTransactionManager transactionManager) {
		this.accounts = accounts;
		this.signupLocks = signupLocks;
		this.sessions = sessions;
		this.attempts = attempts;
		this.clients = clients;
		this.transactions = new TransactionTemplate(transactionManager);
	}

	@Transactional(readOnly = true)
	public List<SocialProvider> list(String authorization) {
		return accounts.findProviders(sessions.requireActiveMember(authorization));
	}

	@Transactional
	public SocialLoginAttemptService.Issued start(String authorization, SocialProvider provider) {
		var session = lockActiveSession(authorization);
		requireConfigured(provider);
		if (!accounts.existsByUserIdAndProvider(session.userId(), provider)) {
			throw new CustomException(ErrorCode.SOCIAL_REAUTHENTICATION_MISMATCH);
		}
		return attempts.issueLink(provider, Purpose.LINK_REAUTH, session.sessionId());
	}

	public SocialLoginAttemptService.Issued reauthenticate(String authorization, SocialProvider existingProvider,
			UUID attemptId, String idToken, SocialProvider targetProvider) {
		sessions.requireActiveMember(authorization);
		if (existingProvider == targetProvider) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		requireConfigured(targetProvider);
		var verified = authenticate(existingProvider, idToken);
		return transactions.execute(status -> {
			var session = lockActiveSession(authorization);
			attempts.consumeLink(attemptId, existingProvider, verified.nonce(), Purpose.LINK_REAUTH, session.sessionId());
			if (accounts.findLinkedUser(existingProvider, verified.providerUserId())
					.filter(account -> account.id() == session.userId()).isEmpty()) {
				throw new CustomException(ErrorCode.SOCIAL_REAUTHENTICATION_MISMATCH);
			}
			if (accounts.existsByUserIdAndProvider(session.userId(), targetProvider)) {
				throw new CustomException(ErrorCode.SOCIAL_ACCOUNT_LINK_CONFLICT);
			}
			return attempts.issueLink(targetProvider, Purpose.LINK_TARGET, session.sessionId());
		});
	}

	public List<SocialProvider> link(String authorization, SocialProvider provider, UUID attemptId, String idToken) {
		sessions.requireActiveMember(authorization);
		var verified = authenticate(provider, idToken);
		try {
			return transactions.execute(status -> {
				// 가입과 계정 연결이 동일한 소셜 식별자를 동시에 생성하지 않도록 직렬화한다.
				signupLocks.lockAccount("signup:" + provider.name() + ":" + verified.providerUserId());
				var session = lockActiveSession(authorization);
				attempts.consumeLink(attemptId, provider, verified.nonce(), Purpose.LINK_TARGET, session.sessionId());
				if (accounts.existsByUserIdAndProvider(session.userId(), provider)
						|| accounts.findLinkedUser(provider, verified.providerUserId()).isPresent()) {
					throw new CustomException(ErrorCode.SOCIAL_ACCOUNT_LINK_CONFLICT);
				}
				accounts.saveAndFlush(SocialAccount.link(session.userId(), provider, verified.providerUserId()));
				return accounts.findProviders(session.userId());
			});
		} catch (DataIntegrityViolationException exception) {
			throw new CustomException(ErrorCode.SOCIAL_ACCOUNT_LINK_CONFLICT, exception);
		}
	}

	private LoginSessionService.MemberSession lockActiveSession(String authorization) {
		var session = sessions.lockMemberSession(authorization);
		sessions.requireActiveMember(authorization);
		return session;
	}

	private OAuthUserInfo authenticate(SocialProvider provider, String idToken) {
		requireConfigured(provider);
		var verified = clients.getClient(provider).authenticate(idToken);
		if (verified.provider() != provider || verified.providerUserId() == null || verified.providerUserId().isBlank()
				|| verified.providerUserId().length() > 255 || verified.nonce() == null) {
			throw new CustomException(ErrorCode.INVALID_SOCIAL_TOKEN);
		}
		return verified;
	}

	private void requireConfigured(SocialProvider provider) {
		if (provider != SocialProvider.GOOGLE && provider != SocialProvider.KAKAO) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		if (!clients.getClient(provider).isConfigured()) {
			throw new CustomException(ErrorCode.SOCIAL_LOGIN_UNAVAILABLE);
		}
	}
}
