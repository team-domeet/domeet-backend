package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.controller.docs.GroupApi;
import com.domeet.backend.domain.group.controller.docs.GroupInvitationApi;
import com.domeet.backend.domain.group.controller.docs.GroupDepartureApi;
import com.domeet.backend.domain.group.dto.GroupDepartureRequest;
import com.domeet.backend.domain.group.dto.GroupDepartureResponse;
import com.domeet.backend.domain.group.dto.GroupInvitationResponse;
import com.domeet.backend.domain.group.dto.GroupRequest;
import com.domeet.backend.domain.group.dto.GroupResponse;
import com.domeet.backend.domain.group.service.GroupInvitationService;
import com.domeet.backend.domain.group.service.GroupService;
import com.domeet.backend.domain.group.service.GroupDepartureService;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
public class GroupController implements GroupApi, GroupInvitationApi, GroupDepartureApi {

	private final GroupService groups;
	private final GroupInvitationService invitations;
	private final GroupDepartureService departures;

	public GroupController(GroupService groups, GroupInvitationService invitations, GroupDepartureService departures) {
		this.groups = groups;
		this.invitations = invitations;
		this.departures = departures;
	}

	@Override
	public ResponseEntity<GroupResponse.UploadedPhoto> uploadPhoto(String authorization, MultipartFile photo) {
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new GroupResponse.UploadedPhoto(groups.uploadGroupPhoto(authorization, photo)));
	}

	@Override
	public ResponseEntity<byte[]> getGroupPhoto(String authorization, long groupId) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
				.body(groups.getGroupPhoto(authorization, groupId));
	}

	@Override
	public ResponseEntity<GroupResponse.Page> list(String authorization, String name, java.util.List<String> regionCodes,
			String gender, java.util.List<Short> interestIds, Short minAge, Short maxAge, String cursor) {
		var page = groups.list(authorization, name, regionCodes, gender, interestIds, minAge, maxAge, cursor);
		var cards = page.groups().stream().map(item -> new GroupResponse.Card(item.id(), item.name(), item.profileImageKey(),
				new GroupResponse.Region(item.region().code(), item.region().name()), item.memberCount(),
				item.interests().stream().map(interest -> new GroupResponse.Interest(interest.id(), interest.name())).toList(),
				item.description(), item.averageAge(), item.memberProfileImageKeys())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new GroupResponse.Page(cards, page.nextCursor()));
	}

	@Override
	public ResponseEntity<GroupResponse.Created> create(String authorization, String requestKey, GroupRequest.Create request) {
		var created = groups.create(authorization, requestKey, new GroupService.GroupFields(request.name(), request.description(),
				request.profileImageKey(), request.regionCode(), request.interestIds()));
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new GroupResponse.Created(created.id(), created.createdAt()));
	}

	@Override
	public ResponseEntity<GroupResponse.Detail> update(String authorization, long groupId, GroupRequest.Update request) {
		var detail = groups.update(authorization, groupId, new GroupService.GroupFields(request.name(), request.description(),
				request.profileImageKey(), request.regionCode(), request.interestIds()));
		var region = new GroupResponse.Region(detail.region().code(), detail.region().name());
		var interests = detail.interests().stream().map(item -> new GroupResponse.Interest(item.id(), item.name())).toList();
		var members = detail.members().stream().map(item -> new GroupResponse.Member(item.nickname(), item.profileImageKey())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new GroupResponse.Detail(detail.id(), detail.name(),
				detail.profileImageKey(), detail.description(), region, interests, members, detail.memberCount(), detail.isFavorite()));
	}

	@Override
	public ResponseEntity<GroupResponse.Detail> getDetail(String authorization, long groupId) {
		var detail = groups.getDetail(authorization, groupId);
		var region = new GroupResponse.Region(detail.region().code(), detail.region().name());
		var interests = detail.interests().stream().map(item -> new GroupResponse.Interest(item.id(), item.name())).toList();
		var members = detail.members().stream()
				.map(item -> new GroupResponse.Member(item.nickname(), item.profileImageKey())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new GroupResponse.Detail(detail.id(), detail.name(),
				detail.profileImageKey(), detail.description(), region, interests, members, detail.memberCount(), detail.isFavorite()));
	}

	@Override
	public ResponseEntity<byte[]> getPublicMemberPhoto(String authorization, long groupId, String key) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
				.body(groups.getPublicMemberPhoto(authorization, groupId, key));
	}

	@Override
	public ResponseEntity<GroupResponse.PublicProfiles> getPublicMemberProfiles(String authorization, long groupId) {
		var profiles = groups.getPublicMemberProfiles(authorization, groupId).stream()
				.map(profile -> new GroupResponse.PublicProfile(profile.nickname(), profile.profileImageKey(), profile.bio(),
						profile.interests().stream().map(interest -> new GroupResponse.Interest(interest.id(), interest.name())).toList(),
						profile.age(), profile.gender(), profile.isLeader()))
				.toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new GroupResponse.PublicProfiles(profiles));
	}

	@Override
	public ResponseEntity<GroupInvitationResponse.Issued> issue(String authorization, long groupId) {
		var issued = invitations.issue(authorization, groupId);
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.header("Referrer-Policy", "no-referrer")
				.body(new GroupInvitationResponse.Issued(issued.token(), issued.expiresAt()));
	}

	@Override
	public ResponseEntity<GroupInvitationResponse.Preview> preview(String token) {
		var preview = invitations.preview(token);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer")
				.body(new GroupInvitationResponse.Preview(preview.groupId(), preview.groupName(), preview.profileImageKey(),
						preview.memberCount(), preview.expiresAt()));
	}

	@Override
	public ResponseEntity<GroupInvitationResponse.Accepted> accept(String authorization, String token) {
		var accepted = invitations.accept(authorization, token);
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer")
				.body(new GroupInvitationResponse.Accepted(accepted.groupId(), accepted.joinedAt()));
	}

	@Override
	public ResponseEntity<GroupDepartureResponse.Management> management(String authorization, long groupId) {
		var info = departures.management(authorization, groupId);
		var candidates = info.candidates().stream()
				.map(row -> new GroupDepartureResponse.Candidate(row.userId(), row.nickname())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new GroupDepartureResponse.Management(info.canManage(), info.isLeader(), info.memberCount(), candidates));
	}

	@Override
	public ResponseEntity<Void> leave(String authorization, long groupId) {
		departures.leave(authorization, groupId);
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<GroupDepartureResponse.PendingDelegations> pending(String authorization, long groupId) {
		var items = departures.pendingFor(authorization, groupId).stream()
				.map(item -> new GroupDepartureResponse.PendingDelegation(item.delegationId(), item.requesterUserId(), item.expiresAt()))
				.toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new GroupDepartureResponse.PendingDelegations(items));
	}

	@Override
	public ResponseEntity<GroupDepartureResponse.DelegationCreated> delegate(String authorization, long groupId,
			GroupDepartureRequest.CreateDelegation request) {
		var created = departures.delegate(authorization, groupId, request.targetUserId());
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new GroupDepartureResponse.DelegationCreated(created.delegationId(), created.expiresAt()));
	}

	@Override
	public ResponseEntity<Void> acceptDelegation(String authorization, long groupId, long delegationId) {
		if (!departures.accept(authorization, groupId, delegationId)) {
			throw new CustomException(ErrorCode.GROUP_DELEGATION_CONFLICT);
		}
		return ResponseEntity.noContent().build();
	}

	@Override
	public ResponseEntity<Void> rejectDelegation(String authorization, long groupId, long delegationId) {
		if (!departures.reject(authorization, groupId, delegationId)) {
			throw new CustomException(ErrorCode.GROUP_DELEGATION_CONFLICT);
		}
		return ResponseEntity.noContent().build();
	}
}
