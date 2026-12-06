package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.controller.docs.GroupApi;
import com.domeet.backend.domain.group.dto.GroupRequest;
import com.domeet.backend.domain.group.dto.GroupResponse;
import com.domeet.backend.domain.group.service.GroupService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GroupController implements GroupApi {

	private final GroupService groups;

	public GroupController(GroupService groups) {
		this.groups = groups;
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
				.map(item -> new GroupResponse.Member(item.userId(), item.nickname(), item.profileImageKey())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new GroupResponse.Detail(detail.id(), detail.name(),
				detail.profileImageKey(), detail.description(), region, interests, members, detail.memberCount()));
	}
}
