package com.domeet.backend.domain.user.controller;

import com.domeet.backend.domain.user.controller.docs.UserApi;
import com.domeet.backend.domain.user.dto.UserResponse;
import com.domeet.backend.domain.user.service.ProfileAccess;
import com.domeet.backend.domain.user.service.UserService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UserController implements UserApi {
	private final ProfileAccess access;
	private final UserService users;

	public UserController(ProfileAccess access, UserService users) {
		this.access = access;
		this.users = users;
	}

	@Override
	public ResponseEntity<UserResponse.Profile> getMyProfile(String authorization) {
		var profile = users.getProfile(access.requireProfileMember(authorization));
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(toResponse(profile));
	}

	@Override
	public ResponseEntity<UserResponse.ProfileEdit> getMyProfileForEdit(String authorization) {
		var details = users.getProfileForEdit(access.requireProfileMember(authorization));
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
