package com.domeet.backend.domain.group.service;

public interface GroupCreationEligibility {
	void requireEligible(long userId);
}
