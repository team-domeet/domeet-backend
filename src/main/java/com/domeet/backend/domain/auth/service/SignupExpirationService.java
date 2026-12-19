package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.repository.SignupProgressRepository;
import com.domeet.backend.domain.user.service.ProfilePhotoStorage;
import com.domeet.backend.global.persistence.DatabaseClock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SignupExpirationService {
	private final SignupProgressRepository progress;
	private final ProfilePhotoStorage photos;
	private final DatabaseClock clock;
	private final AppleAuthorizationService appleAuthorizations;

	public SignupExpirationService(SignupProgressRepository progress, ProfilePhotoStorage photos, DatabaseClock clock,
			AppleAuthorizationService appleAuthorizations) {
		this.progress = progress;
		this.photos = photos;
		this.clock = clock;
		this.appleAuthorizations = appleAuthorizations;
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	@Transactional
	public int removeExpiredSignups() {
		var expired = progress.lockExpiredPendingUsers(clock.statementTime(), 100);
		expired.forEach(this::removeLockedPendingSignup);
		return expired.size();
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void removeLockedPendingSignup(long userId) {
		appleAuthorizations.requestRevocation(userId, clock.statementTime());
		removeLockedPendingSignupForRestart(userId);
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void removeLockedPendingSignupForRestart(long userId) {
		// Clear the expired user's files before deleting the row so failed I/O can be retried.
		photos.removeMemberPhotos(userId);
		progress.deletePendingProgress(userId);
		progress.deletePendingSocialAccounts(userId);
		if (progress.deletePendingUser(userId) != 1) {
			throw new IllegalStateException("Expired signup must belong to a pending user");
		}
	}
}
