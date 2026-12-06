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
public class GroupInvitationController implements GroupInvitationApi.Issue {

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
}
