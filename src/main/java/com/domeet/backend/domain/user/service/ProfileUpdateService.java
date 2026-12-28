package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserProfileRepository;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProfileUpdateService {
	private final ProfileAccess access;
	private final UserRepository users;
	private final UserProfileRepository profiles;
	private final UserService userService;
	private final DatabaseClock clock;
	private final ProfilePhotoStorage photos;
	private final NicknamePolicy nicknames;

	public ProfileUpdateService(ProfileAccess access, UserRepository users, UserProfileRepository profiles,
			UserService userService, DatabaseClock clock, ProfilePhotoStorage photos, NicknamePolicy nicknames) {
		this.access = access;
		this.users = users;
		this.profiles = profiles;
		this.userService = userService;
		this.clock = clock;
		this.photos = photos;
		this.nicknames = nicknames;
	}

	@Transactional
	public UserService.Visibility updateVisibility(String authorization, boolean agePublic, boolean genderPublic) {
		long userId = lockProfileMember(authorization);
		var profile = profiles.findById(userId).orElseThrow(() -> new CustomException(ErrorCode.USER_PROFILE_NOT_FOUND));
		profile.changeVisibility(agePublic, genderPublic, clock.statementTime());
		return new UserService.Visibility(profile.isAgePublic(), profile.isGenderPublic());
	}

	// 세션 폐기와 같은 회원 잠금을 잡은 뒤 인증 상태를 다시 확인한다.
	private long lockProfileMember(String authorization) {
		long userId = access.requireProfileMember(authorization);
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		access.requireProfileMember(authorization);
		return userId;
	}

	@Transactional
	public UUID uploadPhoto(String authorization, MultipartFile photo) {
		long userId = lockProfileMember(authorization);
		if (!profiles.existsById(userId)) {
			throw new CustomException(ErrorCode.USER_PROFILE_NOT_FOUND);
		}
		return photos.upload(userId, photo);
	}

	@Transactional
	public UserService.ProfileEditDetails update(String authorization, Details input) {
		long userId = lockProfileMember(authorization);
		var profile = profiles.findById(userId).orElseThrow(() -> new CustomException(ErrorCode.USER_PROFILE_NOT_FOUND));
		var interests = Set.copyOf(input.interestIds());
		if (interests.size() != input.interestIds().size() || !profiles.isActiveNeighborhood(input.regionCode())
				|| profiles.countActiveInterests(interests) != interests.size()) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
		if (input.photoId() != null) {
			profile.replacePhoto(photos.requireOwnedPhoto(userId, input.photoId()));
		}
		profile.updateDetails(nicknames.validate(input.nickname()), input.gender(), input.regionCode(), input.bio(), interests, clock.statementTime());
		profiles.flush();
		return userService.getProfileForEdit(userId);
	}

	public record Details(String nickname, String gender, String regionCode, String bio, List<Short> interestIds, UUID photoId) {
	}
}
