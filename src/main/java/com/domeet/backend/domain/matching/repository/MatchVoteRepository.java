package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVote;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchVoteRepository extends JpaRepository<MatchVote, Long> {
	Optional<MatchVote> findByMatchVoteGroupIdAndUserId(long matchVoteGroupId, long userId);
}
