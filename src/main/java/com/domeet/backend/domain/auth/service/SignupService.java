package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.repository.SignupProgressRepository;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository;
import com.domeet.backend.domain.terms.dto.TermsRequest.Item;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.service.UserService;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SignupService {

	private final TermsService terms;
	private final UserService users;
	private final SocialAccountRepository socialAccounts;
	private final SignupProgressRepository progress;

	public SignupService(TermsService terms, UserService users, SocialAccountRepository socialAccounts,
			SignupProgressRepository progress) {
		this.terms = terms;
		this.users = users;
		this.socialAccounts = socialAccounts;
		this.progress = progress;
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public Outcome consentForGoogle(String subject, List<Item> consents) {
		var validatedConsent = terms.validateConsents(consents);
		if (validatedConsent.isEmpty()) {
			return Outcome.INVALID_CONSENTS;
		}
		var consent = validatedConsent.get();
		progress.lockGoogleSignup(subject);
		var linkedUser = socialAccounts.findLinkedUser("GOOGLE", subject);
		if (linkedUser.isPresent()) {
			var user = linkedUser.get();
			boolean alreadyRecorded = user.status() == UserStatus.PENDING
					&& progress.hasRecordedConsent(user.id(), consent);
			return alreadyRecorded ? Outcome.ACCEPTED : Outcome.CONFLICT;
		}

		long userId = users.createPending();
		socialAccounts.linkGoogle(userId, subject);
		progress.createForIdentityVerification(userId, consent);
		return Outcome.ACCEPTED;
	}

	public enum Outcome {
		ACCEPTED, INVALID_CONSENTS, CONFLICT
	}
}
