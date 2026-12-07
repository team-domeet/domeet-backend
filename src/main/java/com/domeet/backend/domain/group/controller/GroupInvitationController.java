package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.controller.docs.GroupInvitationApi;
import com.domeet.backend.domain.group.dto.GroupInvitationResponse;
import com.domeet.backend.domain.group.service.GroupInvitationService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "그룹 초대")
public class GroupInvitationController implements GroupInvitationApi {

	private final GroupInvitationService invitations;

	public GroupInvitationController(GroupInvitationService invitations) {
		this.invitations = invitations;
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
