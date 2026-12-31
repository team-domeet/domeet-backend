package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.client.oauth.KakaoUnlinkClient;
import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.repository.SocialAccountRepository;
import com.domeet.backend.domain.group.service.GroupDepartureService;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.entity.User;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountWithdrawalService {
	private static final Logger log = LoggerFactory.getLogger(AccountWithdrawalService.class);
	private final LoginSessionService sessions;
	private final UserRepository users;
	private final GroupDepartureService groups;
	private final MatchRequestService matches;
	private final ProfilePhotoStorage photos;
	private final DatabaseClock clock;
	private final SocialAccountRepository socialAccounts;
	private final KakaoUnlinkClient kakaoUnlink;
	private final boolean kakaoUnlinkEnabled;

	public AccountWithdrawalService(LoginSessionService sessions, UserRepository users,
			GroupDepartureService groups, MatchRequestService matches, ProfilePhotoStorage photos, DatabaseClock clock,
			SocialAccountRepository socialAccounts, KakaoUnlinkClient kakaoUnlink,
			@Value("${domeet.auth.kakao-unlink-enabled:false}") boolean kakaoUnlinkEnabled) {
		this.sessions = sessions;
		this.users = users;
		this.groups = groups;
		this.matches = matches;
		this.photos = photos;
		this.clock = clock;
		this.socialAccounts = socialAccounts;
		this.kakaoUnlink = kakaoUnlink;
		this.kakaoUnlinkEnabled = kakaoUnlinkEnabled;
	}

	@Transactional
	public String withdraw(String authorization) {
		long userId = sessions.requireMemberSession(authorization, clock.statementTime());
		// Group changes, login and refresh all serialize on the same account row.
		var user = users.lockById(userId).filter(account -> account.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		sessions.requireMemberSession(authorization, clock.statementTime());
		return withdrawLocked(user);
	}

	@Transactional
	public void withdrawVerifiedAccount(long userId, String verifiedKey) {
		var user = users.findByIdAndVerifiedIdentityKeyAndStatus(userId, verifiedKey, UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.WITHDRAWAL_ACCOUNT_UNAVAILABLE));
		withdrawLocked(user);
	}

	private String withdrawLocked(User user) {
		long userId = user.getId();
		var now = clock.statementTime();
		var remainingGroups = groups.removeWithdrawnMember(userId, now);
		matches.restrictVotingEligibility(remainingGroups, userId, now);
		// Keep the account lock until unlink finishes; a failed call leaves withdrawal retryable.
		if (kakaoUnlinkEnabled) {
			socialAccounts.findSubject(userId, SocialProvider.KAKAO).ifPresent(kakaoUnlink::unlink);
		}
		String googleSubject = socialAccounts.findSubject(userId, SocialProvider.GOOGLE).orElse(null);
		user.withdraw();
		users.deleteWithdrawalPersonalData(userId);
		return googleSubject;
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	@Transactional
	public void removeWithdrawnPhotos() {
		for (var user : users.lockPendingWithdrawalPhotoCleanup()) {
			try {
				photos.removeMemberPhotos(user.getId());
				user.completeProfilePhotoCleanup();
			} catch (CustomException exception) {
				users.deferWithdrawalPhotoCleanup(user.getId());
				log.warn("Could not remove withdrawn profile photos for user {}", user.getId(), exception);
			}
		}
	}
}
