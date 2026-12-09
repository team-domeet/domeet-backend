package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserProfileRepository;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProfileUpdateService {
	private final ProfileAccess access;
	private final UserRepository users;
	private final UserProfileRepository profiles;
	private final UserService userService;
	private final DatabaseClock clock;

	public ProfileUpdateService(ProfileAccess access, UserRepository users, UserProfileRepository profiles,
			UserService userService, DatabaseClock clock) {
		this.access = access;
		this.users = users;
		this.profiles = profiles;
		this.userService = userService;
		this.clock = clock;
	}

	@Transactional
	public UserService.ProfileEditDetails update(String authorization, Details input) {
		long userId = access.requireProfileMember(authorization);
		// Revalidate under the member lock shared with session revocation.
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		access.requireProfileMember(authorization);
		var profile = profiles.findById(userId).orElseThrow(() -> new CustomException(ErrorCode.USER_PROFILE_NOT_FOUND));
		var interests = Set.copyOf(input.interestIds());
		if (interests.size() != input.interestIds().size() || !profiles.isActiveNeighborhood(input.regionCode())
				|| profiles.countActiveInterests(interests) != interests.size()) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		profile.updateDetails(input.nickname(), input.gender(), input.regionCode(), input.bio(), interests, clock.statementTime());
		profiles.flush();
		return userService.getProfileForEdit(userId);
	}

	public record Details(String nickname, String gender, String regionCode, String bio, List<Short> interestIds) {
	}
}
