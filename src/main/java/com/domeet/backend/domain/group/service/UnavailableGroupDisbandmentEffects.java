package com.domeet.backend.domain.group.service;

import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.time.Instant;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("!group-mock")
public class UnavailableGroupDisbandmentEffects implements GroupDisbandmentEffects {
	@Override
	public void endActiveVotes(long groupId, Instant disbandedAt) {
		unavailable();
	}

	@Override
	public void removeFromDiscovery(long groupId) {
		unavailable();
	}

	@Override
	public void deleteGroupChatContentPreservingEvidence(long groupId, Instant disbandedAt) {
		unavailable();
	}

	@Override
	public void closeOfficialChatsIfGroupHasNoParticipants(long groupId, Instant disbandedAt) {
		unavailable();
	}

	private void unavailable() {
		throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
	}
}
