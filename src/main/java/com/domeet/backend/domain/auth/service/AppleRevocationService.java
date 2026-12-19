package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.client.oauth.AppleOAuthClient;
import com.domeet.backend.domain.auth.repository.AppleAuthorizationRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.security.GeneralSecurityException;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AppleRevocationService {
	private static final Logger log = LoggerFactory.getLogger(AppleRevocationService.class);
	private final AppleAuthorizationRepository authorizations;
	private final AppleCredentialCipher cipher;
	private final AppleOAuthClient apple;
	private final DatabaseClock clock;
	private final TransactionTemplate transactions;

	public AppleRevocationService(AppleAuthorizationRepository authorizations, AppleCredentialCipher cipher,
			AppleOAuthClient apple, DatabaseClock clock, PlatformTransactionManager manager) {
		this.authorizations = authorizations;
		this.cipher = cipher;
		this.apple = apple;
		this.clock = clock;
		this.transactions = new TransactionTemplate(manager);
	}

	@Scheduled(fixedDelay = 60000, initialDelayString = "${domeet.auth.apple-revocation.cleanup-initial-delay-ms:60000}", scheduler = "appleRevocationScheduler")
	public void cleanupExpired() {
		transactions.executeWithoutResult(status -> {
			var now = clock.statementTime();
			authorizations.requestExpiredUnlinked(now.minus(30, ChronoUnit.DAYS), now);
			authorizations.purgeRevoked(now.minus(10, ChronoUnit.MINUTES));
		});
	}

	@Scheduled(fixedDelay = 5000, initialDelayString = "${domeet.auth.apple-revocation.initial-delay-ms:5000}", scheduler = "appleRevocationScheduler")
	public void revokePending() {
		if (!apple.isConfigured() || !cipher.isConfigured()) return;
		for (int index = 0; index < 10 && revokeOne(); index++) {
			// Bound work per tick.
		}
	}

	boolean revokeOne() {
		UUID leaseId = UUID.randomUUID();
		var subjectKey = transactions.execute(status -> {
			var now = clock.statementTime();
			return authorizations.claim(now, now.plusSeconds(120), leaseId).orElse(null);
		});
		if (subjectKey == null) return false;
		var claimed = transactions.execute(status -> authorizations.findClaim(subjectKey, leaseId, clock.statementTime()).orElse(null));
		if (claimed == null) return true;
		try {
			apple.revoke(cipher.decrypt(claimed.getSubjectKey(), claimed.getEncryptedToken()));
		} catch (GeneralSecurityException | CustomException exception) {
			log.warn("Apple credential revocation will be retried");
			transactions.executeWithoutResult(status -> {
				var now = clock.statementTime();
				authorizations.retry(subjectKey, leaseId, now, now.plusSeconds(60));
			});
			return true;
		}
		transactions.executeWithoutResult(status -> authorizations.complete(subjectKey, leaseId, clock.statementTime()));
		return true;
	}
}
