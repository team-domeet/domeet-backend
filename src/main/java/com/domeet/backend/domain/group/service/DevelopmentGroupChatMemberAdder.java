package com.domeet.backend.domain.group.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupChatMemberAdder implements GroupChatMemberAdder {

	private static final Logger log = LoggerFactory.getLogger(DevelopmentGroupChatMemberAdder.class);

	@Override
	public void addMember(long groupId, long userId) {
		log.info("group-mock: chat member addition requested for group {} and member {}; no chat membership is provisioned", groupId, userId);
	}
}
