package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVote;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchVoteRepository extends JpaRepository<MatchVote, Long> {
	boolean existsByMatchVoteGroupIdAndUserId(long matchVoteGroupId, long userId);
}
