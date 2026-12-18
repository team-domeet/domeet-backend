package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.controller.docs.MyGroupApi;
import com.domeet.backend.domain.group.dto.MyGroupRequest;
import com.domeet.backend.domain.group.dto.MyGroupResponse;
import com.domeet.backend.domain.group.service.MyGroupService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MyGroupController implements MyGroupApi {

	private final MyGroupService myGroups;

	public MyGroupController(MyGroupService myGroups) {
		this.myGroups = myGroups;
	}

	@Override
	public ResponseEntity<MyGroupResponse.Groups> getMyGroups(String authorization) {
		var result = myGroups.getMyGroups(authorization);
		var items = result.groups().stream().map(group -> new MyGroupResponse.Item(group.groupId(), group.name(),
				group.profileImageKey(), group.joinedAt(), group.isSelected(), group.memberCount())).toList();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new MyGroupResponse.Groups(result.selectedGroupId(), items));
	}

	@Override
	public ResponseEntity<MyGroupResponse.Selected> selectMyGroup(String authorization, MyGroupRequest.Select request) {
		long selectedGroupId = myGroups.selectGroup(authorization, request.groupId());
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
				.body(new MyGroupResponse.Selected(selectedGroupId));
	}
}
