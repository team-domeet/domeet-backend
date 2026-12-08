package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVoteGroup;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MatchVoteGroupRepository extends JpaRepository<MatchVoteGroup, Long> {
	@Query("select g from MatchVoteGroup g where g.matchRequestId=:matchRequestId")
	List<MatchVoteGroup> findAllByMatchRequestId(long matchRequestId);
}
