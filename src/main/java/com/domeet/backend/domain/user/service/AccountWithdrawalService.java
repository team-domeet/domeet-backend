package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.service.AppleAuthorizationService;
import com.domeet.backend.domain.group.service.GroupDepartureService;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
	private final AppleAuthorizationService appleAuthorizations;

	public AccountWithdrawalService(LoginSessionService sessions, UserRepository users,
			GroupDepartureService groups, MatchRequestService matches, ProfilePhotoStorage photos, DatabaseClock clock,
			AppleAuthorizationService appleAuthorizations) {
		this.sessions = sessions;
		this.users = users;
		this.groups = groups;
		this.matches = matches;
		this.photos = photos;
		this.clock = clock;
		this.appleAuthorizations = appleAuthorizations;
	}

	@Transactional
	public void withdraw(String authorization) {
		long userId = sessions.requireMemberSession(authorization, clock.statementTime());
		// Group changes, login and refresh all serialize on the same account row.
		var user = users.lockById(userId).filter(account -> account.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		var now = clock.statementTime();
		sessions.requireMemberSession(authorization, now);
		var remainingGroups = groups.removeWithdrawnMember(userId, now);
		matches.restrictVotingEligibility(remainingGroups, userId, now);
		user.withdraw();
		appleAuthorizations.requestRevocation(userId, now);
		users.deleteWithdrawalPersonalData(userId);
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
