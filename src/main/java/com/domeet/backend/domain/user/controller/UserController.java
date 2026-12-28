package com.domeet.backend.domain.user.controller;

import com.domeet.backend.domain.user.controller.docs.UserApi;
import com.domeet.backend.domain.user.dto.UserResponse;
import com.domeet.backend.domain.user.dto.UserRequest;
import com.domeet.backend.domain.user.service.AccountWithdrawalService;
import com.domeet.backend.domain.user.service.ProfileAccess;
import com.domeet.backend.domain.user.service.ProfileUpdateService;
import com.domeet.backend.domain.user.service.UserBlockService;
import com.domeet.backend.domain.user.service.UserService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.util.UriUtils;
import java.nio.charset.StandardCharsets;

@RestController
public class UserController implements UserApi {
	private final ProfileAccess access;
	private final UserService users;
	private final ProfileUpdateService updates;
	private final AccountWithdrawalService withdrawal;
	private final UserBlockService blocks;

	public UserController(ProfileAccess access, UserService users, ProfileUpdateService updates,
			AccountWithdrawalService withdrawal, UserBlockService blocks) {
		this.access = access;
		this.users = users;
		this.updates = updates;
		this.withdrawal = withdrawal;
		this.blocks = blocks;
	}

	@Override
	public ResponseEntity<UserResponse.Visibility> getMyProfileVisibility(String authorization) {
		return visibilityResponse(users.getVisibility(access.requireProfileMember(authorization)));
	}

	@Override
	public ResponseEntity<UserResponse.Visibility> updateMyProfileVisibility(String authorization, UserRequest.Visibility request) {
		return visibilityResponse(updates.updateVisibility(authorization, request.agePublic(), request.genderPublic()));
	}

	private ResponseEntity<UserResponse.Visibility> visibilityResponse(UserService.Visibility visibility) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new UserResponse.Visibility(visibility.agePublic(), visibility.genderPublic()));
	}

	@Override
	public ResponseEntity<UserResponse.ProfileOptions> getProfileOptions() {
		var options = users.getProfileOptions();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new UserResponse.ProfileOptions(
				options.regions().stream().map(region -> new UserResponse.Region(region.code(), region.name())).toList(),
				options.interests().stream().map(interest -> new UserResponse.Interest(interest.id(), interest.name())).toList()));
	}

	@Override
	public ResponseEntity<Void> withdrawMyAccount(String authorization) {
		String googleSubject = withdrawal.withdraw(authorization);
		var response = ResponseEntity.noContent().cacheControl(CacheControl.noStore());
		if (googleSubject != null) {
			response.header("X-Domeet-Google-Unlink-Subject", UriUtils.encode(googleSubject, StandardCharsets.UTF_8));
		}
		return response.build();
	}

	@Override
	public ResponseEntity<byte[]> getMyProfilePhoto(String authorization) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
				.body(users.getProfilePhoto(access.requireProfileMember(authorization)));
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
				request.gender().name(), request.regionCode(), request.bio(), request.interestIds(), request.photoId())));
	}

	@Override
	public ResponseEntity<UserResponse.UploadedPhoto> uploadMyProfilePhoto(String authorization, MultipartFile photo) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new UserResponse.UploadedPhoto(updates.uploadPhoto(authorization, photo)));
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

	@Override
	public ResponseEntity<Void> blockUser(String authorization, UserRequest.Block request) {
		blocks.block(authorization, request.targetUserId());
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@Override
	public ResponseEntity<Void> unblockUser(String authorization, long targetUserId) {
		blocks.unblock(authorization, targetUserId);
		return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
	}

	@Override
	public ResponseEntity<UserResponse.BlockedUsers> listBlockedUsers(String authorization) {
		var users = blocks.list(authorization).stream()
				.map(user -> new UserResponse.BlockedUser(user.userId(), user.nickname(), user.blockedAt())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new UserResponse.BlockedUsers(users));
	}
}
