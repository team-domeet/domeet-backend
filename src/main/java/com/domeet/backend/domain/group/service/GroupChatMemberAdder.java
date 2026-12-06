package com.domeet.backend.domain.group.service;

public interface GroupChatMemberAdder {
	void addMember(long groupId, long userId);
}
