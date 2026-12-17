package com.domeet.backend.domain.notification.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.notification.repository.UserPushTokenRepository;
import com.domeet.backend.global.persistence.DatabaseClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PushTokenService {
	private final LoginSessionService sessions;
	private final UserPushTokenRepository tokens;
	private final DatabaseClock clock;

	public PushTokenService(LoginSessionService sessions, UserPushTokenRepository tokens, DatabaseClock clock) {
		this.sessions = sessions;
		this.tokens = tokens;
		this.clock = clock;
	}

	@Transactional
	public void register(String authorization, String token, String platform) {
		var session = sessions.lockMemberSession(authorization);
		var now = clock.statementTime();
		sessions.requireActiveMember(authorization, now);
		tokens.deactivateOtherTokens(session.sessionId(), token);
		tokens.register(session.userId(), session.sessionId(), token, platform, now);
	}

	@Transactional
	public void unregister(String authorization) {
		var session = sessions.lockMemberSession(authorization);
		tokens.deactivateSession(session.sessionId());
	}
}
