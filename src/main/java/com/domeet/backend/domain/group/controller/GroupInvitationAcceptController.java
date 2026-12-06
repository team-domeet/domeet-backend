package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.controller.docs.GroupInvitationApi;
import com.domeet.backend.domain.group.dto.GroupInvitationResponse;
import com.domeet.backend.domain.group.service.GroupInvitationService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "그룹 초대")
public class GroupInvitationAcceptController implements GroupInvitationApi.Accept {

	private final GroupInvitationService invitations;

	public GroupInvitationAcceptController(GroupInvitationService invitations) {
		this.invitations = invitations;
	}

	@Override
	public ResponseEntity<GroupInvitationResponse.Accepted> accept(String authorization, String token) {
		var accepted = invitations.accept(authorization, token);
		return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer")
				.body(new GroupInvitationResponse.Accepted(accepted.groupId(), accepted.joinedAt()));
	}
}
