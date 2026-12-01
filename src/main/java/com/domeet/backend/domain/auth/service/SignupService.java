package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.entity.SignupProgress;
import com.domeet.backend.domain.auth.entity.SocialAccount;
import com.domeet.backend.domain.auth.enums.SignupStep;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.repository.SignupProgressRepository;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository;
import com.domeet.backend.domain.terms.service.TermsService.Term;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.service.UserService;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SignupService {

	private final TermsService terms;
	private final UserService users;
	private final SocialAccountRepository socialAccounts;
	private final SignupProgressRepository progress;
	private final DatabaseClock clock;

	public SignupService(TermsService terms, UserService users, SocialAccountRepository socialAccounts,
			SignupProgressRepository progress, DatabaseClock clock) {
		this.terms = terms;
		this.users = users;
		this.socialAccounts = socialAccounts;
		this.progress = progress;
		this.clock = clock;
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public Outcome consentForGoogle(String subject, List<Term> consents) {
		var validatedConsent = terms.validateConsents(consents);
		if (validatedConsent.isEmpty()) {
			return Outcome.INVALID_CONSENTS;
		}
		var versions = validatedConsent.get();
		progress.lockAccount("signup:" + SocialProvider.GOOGLE.name() + ":" + subject);
		var now = clock.transactionTime();
		var linkedUser = socialAccounts.findLinkedUser(SocialProvider.GOOGLE, subject);
		if (linkedUser.isPresent()) {
			var user = linkedUser.get();
			boolean alreadyRecorded = user.status() == UserStatus.PENDING
					&& progress.findByUserIdAndStep(user.id(), SignupStep.IDENTITY_VERIFICATION)
							.map(saved -> saved.hasRecordedConsent(versions, now)).orElse(false);
			return alreadyRecorded ? Outcome.ACCEPTED : Outcome.CONFLICT;
		}

		long userId = users.createPending();
		socialAccounts.save(SocialAccount.linkGoogle(userId, subject));
		progress.saveAndFlush(SignupProgress.beginIdentityVerification(userId, versions, now));
		return Outcome.ACCEPTED;
	}

	@Transactional(readOnly = true)
	public Optional<SignupStep> resumeStep(long userId) {
		return progress.findById(userId)
				.filter(saved -> !saved.isExpired(clock.statementTime()))
				.map(SignupProgress::getStep);
	}

	public enum Outcome {
		ACCEPTED, INVALID_CONSENTS, CONFLICT
	}
}
