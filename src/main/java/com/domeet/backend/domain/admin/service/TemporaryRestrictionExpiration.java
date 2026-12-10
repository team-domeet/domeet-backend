package com.domeet.backend.domain.admin.service;

import com.domeet.backend.domain.admin.repository.UserSanctionRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class TemporaryRestrictionExpiration {
	private final UserSanctionRepository sanctions;
	private final TemporaryRestrictionService restrictions;

	public TemporaryRestrictionExpiration(UserSanctionRepository sanctions, TemporaryRestrictionService restrictions) {
		this.sanctions = sanctions;
		this.restrictions = restrictions;
	}

	@Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
	public void expire() {
		sanctions.findDueUserIds().forEach(restrictions::expireForUser);
	}
}
