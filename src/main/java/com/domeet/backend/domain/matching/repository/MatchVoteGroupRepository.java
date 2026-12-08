package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVoteGroup;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchVoteGroupRepository extends JpaRepository<MatchVoteGroup, Long> {
}
