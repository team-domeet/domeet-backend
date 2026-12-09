package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.user.entity.User;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.domain.user.repository.UserProfileRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

	private final UserRepository users;
	private final UserProfileRepository profiles;

	public UserService(UserRepository users, UserProfileRepository profiles) {
		this.users = users;
		this.profiles = profiles;
	}

	@Transactional
	public long createPending() {
		return users.save(User.createPending()).getId();
	}

	@Transactional(readOnly = true)
	public Profile getProfile(long userId) {
		return profileOf(profiles.findProfileDetails(userId));
	}

	@Transactional(readOnly = true)
	public ProfileEditDetails getProfileForEdit(long userId) {
		var rows = profiles.findProfileEditDetails(userId);
		var profile = profileOf(rows);
		var fields = rows.getFirst();
		return new ProfileEditDetails(profile, fields.getGender(), fields.getBirthYear());
	}

	private Profile profileOf(List<? extends UserProfileRepository.ProfileRow> rows) {
		if (rows.isEmpty()) {
			throw new CustomException(ErrorCode.USER_PROFILE_NOT_FOUND);
		}
		var profile = rows.getFirst();
		var interests = rows.stream().filter(row -> row.getInterestId() != null)
				.map(row -> new InterestDetail(row.getInterestId(), row.getInterestName())).toList();
		return new Profile(profile.getNickname(), profile.getProfileImageKey(), profile.getBio(),
				new RegionDetail(profile.getRegionCode(), profile.getRegionName()), interests);
	}

	public record Profile(String nickname, String profileImageKey, String bio, RegionDetail region,
			List<InterestDetail> interests) {
	}

	public record RegionDetail(String code, String name) {
	}

	public record InterestDetail(short id, String name) {
	}

	public record ProfileEditDetails(Profile profile, String gender, Short birthYear) {
	}
}
