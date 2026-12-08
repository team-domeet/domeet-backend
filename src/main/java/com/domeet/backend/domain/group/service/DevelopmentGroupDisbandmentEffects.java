package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.discover.repository.FavoriteGroupRepository;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("group-mock")
public class DevelopmentGroupDisbandmentEffects implements GroupDisbandmentEffects {
	private static final Logger log = LoggerFactory.getLogger(DevelopmentGroupDisbandmentEffects.class);
	private final FavoriteGroupRepository favorites;

	public DevelopmentGroupDisbandmentEffects(FavoriteGroupRepository favorites) {
		this.favorites = favorites;
	}

	@Override
	public void endActiveVotes(long groupId, Instant disbandedAt) {
		log.info("group-mock: active vote termination requested for group {} at {}; no vote data is changed", groupId, disbandedAt);
	}

	@Override
	public void removeFromDiscovery(long groupId) {
		favorites.removeAllByGroupId(groupId);
		log.info("group-mock: favorite group records removed for group {}", groupId);
	}

	@Override
	public void deleteGroupChatContentPreservingEvidence(long groupId, Instant disbandedAt) {
		log.info("group-mock: group chat cleanup requested for group {} at {}; no chat or report data is changed", groupId, disbandedAt);
	}

	@Override
	public void closeOfficialChatsIfGroupHasNoParticipants(long groupId, Instant disbandedAt) {
		log.info("group-mock: empty official chat closure check requested for group {} at {}; no chat data is changed", groupId, disbandedAt);
	}
}
