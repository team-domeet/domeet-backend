package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.user.service.ProfilePhotoStorage;
import com.domeet.backend.domain.user.service.NicknamePolicy;

import com.domeet.backend.domain.auth.entity.SignupProgress;
import com.domeet.backend.domain.auth.entity.SocialAccount;
import com.domeet.backend.domain.auth.enums.SignupStep;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.repository.SignupProgressRepository;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository;
import com.domeet.backend.domain.terms.service.TermsService.Term;
import com.domeet.backend.domain.terms.service.TermsService;
import com.domeet.backend.domain.user.entity.User;
import com.domeet.backend.domain.user.entity.UserProfile;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserProfileRepository;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.domain.user.service.UserService;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class SignupService {

	private final TermsService terms;
	private final UserService users;
	private final SocialAccountRepository socialAccounts;
	private final SignupProgressRepository progress;
	private final DatabaseClock clock;
	private final UserRepository userRepository;
	private final UserProfileRepository profiles;
	private final ProfilePhotoStorage photos;
	private final SignupExpirationService expiration;
	private final NicknamePolicy nicknames;

	public SignupService(TermsService terms, UserService users, SocialAccountRepository socialAccounts,
			SignupProgressRepository progress, DatabaseClock clock, UserRepository userRepository,
			UserProfileRepository profiles, ProfilePhotoStorage photos, SignupExpirationService expiration, NicknamePolicy nicknames) {
		this.terms = terms;
		this.users = users;
		this.socialAccounts = socialAccounts;
		this.progress = progress;
		this.clock = clock;
		this.userRepository = userRepository;
		this.profiles = profiles;
		this.photos = photos;
		this.expiration = expiration;
		this.nicknames = nicknames;
	}

	@Transactional(isolation = Isolation.READ_COMMITTED)
	public Outcome consent(SocialProvider provider, String subject, List<Term> consents) {
		var validatedConsent = terms.validateConsents(consents);
		if (validatedConsent.isEmpty()) {
			return Outcome.INVALID_CONSENTS;
		}
		var versions = validatedConsent.get();
		progress.lockAccount("signup:" + provider.name() + ":" + subject);
		var previous = progress.lockProgress(provider.name(), subject);
		var now = clock.statementTime();
		var linkedUser = socialAccounts.findLinkedUser(provider, subject);
		if (linkedUser.isPresent()) {
			var user = linkedUser.get();
			if (user.status() == UserStatus.PENDING && previous.filter(saved -> saved.getStep() != SignupStep.COMPLETED
					&& saved.isExpired(now)).isPresent()) {
				expiration.removeLockedPendingSignup(user.id());
			} else {
				boolean alreadyRecorded = user.status() == UserStatus.PENDING
						&& previous.map(saved -> saved.hasRecordedConsent(versions, now)).orElse(false);
				if (!terms.isDraft() && user.status() == UserStatus.PENDING && previous.isPresent()
						&& !previous.get().isExpired(now) && previous.get().getStep() != SignupStep.COMPLETED) {
					if (!alreadyRecorded) {
						previous.get().renewConsent(versions, now);
					}
					return Outcome.ACCEPTED;
				}
				return alreadyRecorded && previous.get().getStep() == SignupStep.IDENTITY_VERIFICATION
						? Outcome.ACCEPTED : Outcome.CONFLICT;
			}
		}

		long userId = users.createPending();
		socialAccounts.save(SocialAccount.link(userId, provider, subject));
		progress.saveAndFlush(SignupProgress.beginIdentityVerification(userId, versions, now));
		return Outcome.ACCEPTED;
	}

	@Transactional(readOnly = true)
	public Optional<SignupStep> resumeStep(long userId) {
		return progress.findById(userId)
				.filter(saved -> !saved.isExpired(clock.statementTime()))
				.map(saved -> requiresConsent(saved, clock.statementTime()) ? SignupStep.TERMS : saved.getStep());
	}

	@Transactional(readOnly = true)
	public boolean canRestart(long userId) {
		return progress.canRestart(userId);
	}

	@Transactional
	public void saveProfile(SignupTokenIssuer.VerifiedSignupToken token, ProfileDraft input) {
		var saved = lockProgress(token);
		if (saved.getStep() != SignupStep.PROFILE && saved.getStep() != SignupStep.INTERESTS) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		var user = verifiedUser(saved);
		if (user.getStatus() != UserStatus.PENDING) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		if (!profiles.isActiveNeighborhood(input.regionCode())) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		String imageKey = photos.requireOwnedPhoto(user.getId(), input.photoId());
		var fields = new HashMap<String, String>();
		fields.put("imageKey", imageKey);
		fields.put("nickname", nicknames.validate(input.nickname()));
		fields.put("gender", input.gender());
		fields.put("regionCode", input.regionCode());
		if (input.bio() != null) {
			fields.put("bio", input.bio());
		}
		saved.saveProfile(fields, clock.statementTime());
	}

	@Transactional
	public OptionalLong complete(SignupTokenIssuer.VerifiedSignupToken token, List<Short> interestIds) {
		var saved = lockProgress(token);
		var user = verifiedUser(saved);
		var interests = Set.copyOf(interestIds);
		if (interests.size() != interestIds.size()) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		if (user.getStatus() == UserStatus.ACTIVE && saved.getStep() == SignupStep.COMPLETED
				&& profiles.findById(user.getId()).filter(profile -> profile.hasInterests(interests)).isPresent()) {
			// A completed signup token may acknowledge a retry but must never issue another session.
			return OptionalLong.empty();
		}
		if (user.getStatus() != UserStatus.PENDING || saved.getStep() != SignupStep.INTERESTS) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		String region = saved.profileField("regionCode");
		if (!profiles.isActiveNeighborhood(region) || profiles.countActiveInterests(interests) != interests.size()) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		var now = clock.statementTime();
		profiles.save(new UserProfile(user.getId(), nicknames.validate(saved.profileField("nickname")),
				saved.profileField("imageKey"), saved.profileField("gender"), region,
				saved.profileField("bio"), interests, now));
		user.activate();
		saved.complete(now);
		return OptionalLong.of(user.getId());
	}

	@Transactional
	public UUID uploadPhoto(SignupTokenIssuer.VerifiedSignupToken token, MultipartFile photo) {
		return photos.upload(photoUploadUser(token), photo);
	}

	private long photoUploadUser(SignupTokenIssuer.VerifiedSignupToken token) {
		var saved = lockProgress(token);
		var step = saved.getStep();
		if ((step != SignupStep.PROFILE && step != SignupStep.INTERESTS)
				|| socialAccounts.findLinkedUser(token.provider(), token.subject())
						.filter(user -> user.status() == UserStatus.PENDING).isEmpty()) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		return saved.getUserId();
	}

	private SignupProgress lockProgress(SignupTokenIssuer.VerifiedSignupToken token) {
		var saved = progress.lockProgress(token.provider().name(), token.subject())
				.orElseThrow(() -> new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT));
		var now = clock.statementTime();
		if (!token.expiresAt().isAfter(now)) {
			throw new CustomException(ErrorCode.INVALID_SIGNUP_TOKEN);
		}
		if (saved.isExpired(now) || requiresConsent(saved, now)) {
			throw new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT);
		}
		return saved;
	}

	private boolean requiresConsent(SignupProgress saved, Instant now) {
		return !terms.isDraft() && saved.getStep() != SignupStep.COMPLETED
				&& !saved.hasRecordedConsent(terms.validateConsents(terms.getRequiredTerms()).orElseThrow(), now);
	}

	private User verifiedUser(SignupProgress saved) {
		return userRepository.findById(saved.getUserId())
				.filter(user -> user.getVerifiedAt() != null && user.getBirthYear() != null
						&& user.getVerifiedIdentityKey() != null)
				.orElseThrow(() -> new CustomException(ErrorCode.SIGNUP_STATE_CONFLICT));
	}

	public record ProfileDraft(UUID photoId, String nickname, String gender, String regionCode, String bio) {
	}

	public enum Outcome {
		ACCEPTED, INVALID_CONSENTS, CONFLICT
	}
}
