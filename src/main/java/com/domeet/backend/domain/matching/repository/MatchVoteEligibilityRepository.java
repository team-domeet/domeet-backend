package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVoteEligibility;
import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MatchVoteEligibilityRepository extends JpaRepository<MatchVoteEligibility, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("""
			select e from MatchVoteEligibility e, MatchVoteGroup g
			where g.id = e.matchVoteGroupId and g.matchRequestId = :matchRequestId and e.userId = :userId
			order by e.id
			""")
	List<MatchVoteEligibility> lockByMatchRequestIdAndUserId(long matchRequestId, long userId);
}
