package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVote;
import com.domeet.backend.domain.matching.enums.MatchVoteChoice;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MatchVoteRepository extends JpaRepository<MatchVote, Long> {
	Optional<MatchVote> findByMatchVoteGroupIdAndUserId(long matchVoteGroupId, long userId);

	@Query("""
			select v.choice from MatchVote v, MatchVoteEligibility e, MatchVoteGroup g
			where g.id=e.matchVoteGroupId and v.matchVoteGroupId=g.id
			and g.matchRequestId=:matchRequestId and e.userId=:userId and v.userId=:userId and e.eligible=true
			""")
	Optional<MatchVoteChoice> findEligibleChoiceByMatchRequestIdAndUserId(long matchRequestId, long userId);
}
