package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.controller.docs.GroupApi;
import com.domeet.backend.domain.group.controller.docs.GroupInvitationApi;
import com.domeet.backend.domain.group.dto.GroupInvitationResponse;
import com.domeet.backend.domain.group.dto.GroupRequest;
import com.domeet.backend.domain.group.dto.GroupResponse;
import com.domeet.backend.domain.group.service.GroupInvitationService;
import com.domeet.backend.domain.group.service.GroupService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GroupController implements GroupApi, GroupInvitationApi {

	private final GroupService groups;
	private final GroupInvitationService invitations;

	public GroupController(GroupService groups, GroupInvitationService invitations) {
		this.groups = groups;
		this.invitations = invitations;
	}

	@Override
	public ResponseEntity<GroupResponse.Created> create(String authorization, String requestKey, GroupRequest.Create request) {
		var created = groups.create(authorization, requestKey, new GroupService.CreateCommand(request.name(), request.description(),
				request.profileImageKey(), request.regionCode(), request.interestIds()));
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
				.body(new GroupResponse.Created(created.id(), created.createdAt()));
	}

	@Override
	public ResponseEntity<GroupResponse.Detail> getDetail(String authorization, long groupId) {
		var detail = groups.getDetail(authorization, groupId);
		var region = new GroupResponse.Region(detail.region().code(), detail.region().name());
		var interests = detail.interests().stream().map(item -> new GroupResponse.Interest(item.id(), item.name())).toList();
		var members = detail.members().stream()
				.map(item -> new GroupResponse.Member(item.nickname(), item.profileImageKey())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new GroupResponse.Detail(detail.id(), detail.name(),
				detail.profileImageKey(), detail.description(), region, interests, members, detail.memberCount()));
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
}
