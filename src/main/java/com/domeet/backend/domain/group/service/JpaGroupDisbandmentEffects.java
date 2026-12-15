package com.domeet.backend.domain.group.service;

import com.domeet.backend.domain.discover.repository.FavoriteGroupRepository;
import com.domeet.backend.domain.matching.service.MatchRequestService;
import java.time.Instant;
import org.springframework.stereotype.Component;

@Component
public class JpaGroupDisbandmentEffects implements GroupDisbandmentEffects {
	private final MatchRequestService matching;
	private final FavoriteGroupRepository favorites;

	public JpaGroupDisbandmentEffects(MatchRequestService matching, FavoriteGroupRepository favorites) {
		this.matching = matching;
		this.favorites = favorites;
	}

	@Override
	public void endActiveVotes(long groupId, Instant disbandedAt) {
		matching.endVotesForDisbandedGroup(groupId, disbandedAt);
	}

	@Override
	public void removeFromDiscovery(long groupId) {
		favorites.removeAllByGroupId(groupId);
	}
}
