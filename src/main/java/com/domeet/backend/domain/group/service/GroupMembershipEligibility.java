package com.domeet.backend.domain.group.service;

public interface GroupMembershipEligibility {
	void requireEligible(long userId);
}
