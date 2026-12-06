package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.controller.docs.GroupInvitationApi;
import com.domeet.backend.domain.group.dto.GroupInvitationResponse;
import com.domeet.backend.domain.group.service.GroupInvitationService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@Tag(name = "그룹 초대")
public class GroupInvitationPreviewController implements GroupInvitationApi.Preview {

	private final GroupInvitationService invitations;

	public GroupInvitationPreviewController(GroupInvitationService invitations) {
		this.invitations = invitations;
	}

	@Override
	public ResponseEntity<GroupInvitationResponse.Preview> preview(String token) {
		var preview = invitations.preview(token);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer")
				.body(new GroupInvitationResponse.Preview(preview.groupId(), preview.groupName(), preview.profileImageKey(),
						preview.memberCount(), preview.expiresAt()));
	}
}
