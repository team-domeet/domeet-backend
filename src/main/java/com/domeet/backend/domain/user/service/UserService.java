package com.domeet.backend.domain.user.service;

import com.domeet.backend.domain.user.entity.User;
import com.domeet.backend.domain.region.repository.RegionRepository;
import com.domeet.backend.domain.interest.repository.InterestRepository;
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
	private final RegionRepository regions;
	private final InterestRepository interests;
	private final ProfilePhotoStorage photos;

	public UserService(UserRepository users, UserProfileRepository profiles,
			RegionRepository regions, InterestRepository interests, ProfilePhotoStorage photos) {
		this.users = users;
		this.profiles = profiles;
		this.regions = regions;
		this.interests = interests;
		this.photos = photos;
	}

	@Transactional
	public long createPending() {
		return users.save(User.createPending()).getId();
	}

	public record Visibility(boolean agePublic, boolean genderPublic) {
	}

	@Transactional(readOnly = true)
	public Visibility getVisibility(long userId) {
		var profile = profiles.findById(userId).orElseThrow(() -> new CustomException(ErrorCode.USER_PROFILE_NOT_FOUND));
		return new Visibility(profile.isAgePublic(), profile.isGenderPublic());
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

	@Transactional(readOnly = true)
	public ProfileOptions getProfileOptions() {
		return new ProfileOptions(regions.findActiveNeighborhoods().stream()
				.map(row -> new RegionDetail(row.getCode(), row.getName())).toList(),
				interests.findActiveInterests().stream()
				.map(row -> new InterestDetail(row.getId(), row.getName())).toList());
	}

	public record ProfileOptions(List<RegionDetail> regions, List<InterestDetail> interests) {
	}

	@Transactional(readOnly = true)
	public byte[] getProfilePhoto(long userId) {
		return photos.readPublishedPhoto(profileOf(profiles.findProfileDetails(userId)).profileImageKey());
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
