package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class UnavailableGroupInformationUpdateEffects implements GroupInformationUpdateEffects {
	@Override
	public void notifyActiveVoteParticipants(long groupId, Instant updatedAt) {
		throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
	}
}
