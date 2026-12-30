package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.auth.client.portone.PortOneClient;
import com.domeet.backend.domain.auth.client.portone.PortOneResponse.VerificationChannel;
import com.domeet.backend.domain.auth.service.IdentityVerificationService;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class WebWithdrawalService {
	private final PortOneClient portOne;
	private final IdentityVerificationService identity;
	private final UserRepository users;
	private final AccountWithdrawalService withdrawal;
	private final DatabaseClock clock;

	public WebWithdrawalService(PortOneClient portOne, IdentityVerificationService identity,
			UserRepository users, AccountWithdrawalService withdrawal, DatabaseClock clock) {
		this.portOne = portOne;
		this.identity = identity;
		this.users = users;
		this.withdrawal = withdrawal;
		this.clock = clock;
	}

	private VerificationChannel channel() {
		if (!portOne.isLive()) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE);
		}
		return portOne.verificationChannel()
				.orElseThrow(() -> new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE));
	}

	public Attempt start() {
		return new Attempt(UUID.randomUUID(), UUID.randomUUID(), clock.statementTime().plus(Duration.ofMinutes(15)), channel());
	}

	public Approval verify(Attempt attempt) {
		if (!attempt.channel().equals(channel())) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_UNAVAILABLE);
		}
		checkExpiry(attempt.expiresAt());
		String key = identity.verifiedIdentityKey(attempt.id());
		var member = users.findByVerifiedIdentityKeyAndStatus(key, UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.WITHDRAWAL_ACCOUNT_UNAVAILABLE));
		checkExpiry(attempt.expiresAt());
		return new Approval(member.getId(), key, UUID.randomUUID(), attempt.expiresAt());
	}

	public void complete(Approval approval) {
		checkExpiry(approval.expiresAt());
		withdrawal.withdrawVerifiedAccount(approval.memberId(), approval.identityKey());
	}

	private void checkExpiry(Instant expiry) {
		if (!expiry.isAfter(clock.statementTime())) {
			throw new CustomException(ErrorCode.IDENTITY_VERIFICATION_ATTEMPT_EXPIRED);
		}
	}

	public record Attempt(UUID id, UUID token, Instant expiresAt, VerificationChannel channel) {}

	public record Approval(long memberId, String identityKey, UUID token, Instant expiresAt) {
		@Override
		public String toString() {
			return "Approval[redacted]";
		}
	}
}
