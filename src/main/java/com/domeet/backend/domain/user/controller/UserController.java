package com.domeet.backend.domain.user.controller;

import com.domeet.backend.domain.user.controller.docs.UserApi;
import com.domeet.backend.domain.user.dto.UserResponse;
import com.domeet.backend.domain.user.dto.UserRequest;
import com.domeet.backend.domain.user.service.ProfileAccess;
import com.domeet.backend.domain.user.service.ProfileUpdateService;
import com.domeet.backend.domain.user.service.UserService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController implements UserApi {
	private final ProfileAccess access;
	private final UserService users;
	private final ProfileUpdateService updates;

	public UserController(ProfileAccess access, UserService users, ProfileUpdateService updates) {
		this.access = access;
		this.users = users;
		this.updates = updates;
	}

	@Override
	public ResponseEntity<UserResponse.Profile> getMyProfile(String authorization) {
		var profile = users.getProfile(access.requireProfileMember(authorization));
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(toResponse(profile));
	}

	@Override
	public ResponseEntity<UserResponse.ProfileEdit> getMyProfileForEdit(String authorization) {
		return toEditResponse(users.getProfileForEdit(access.requireProfileMember(authorization)));
	}

	@Override
	public ResponseEntity<UserResponse.ProfileEdit> updateMyProfileDetails(String authorization, UserRequest.UpdateProfileDetails request) {
		return toEditResponse(updates.update(authorization, new ProfileUpdateService.Details(request.nickname(),
				request.gender().name(), request.regionCode(), request.bio(), request.interestIds())));
	}

	private ResponseEntity<UserResponse.ProfileEdit> toEditResponse(UserService.ProfileEditDetails details) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new UserResponse.ProfileEdit(toResponse(details.profile()), details.gender(), details.birthYear()));
	}

	private UserResponse.Profile toResponse(UserService.Profile profile) {
		var region = new UserResponse.Region(profile.region().code(), profile.region().name());
		var interests = profile.interests().stream()
				.map(interest -> new UserResponse.Interest(interest.id(), interest.name())).toList();
		return new UserResponse.Profile(profile.nickname(), profile.profileImageKey(), profile.bio(), region, interests);
	}
}
