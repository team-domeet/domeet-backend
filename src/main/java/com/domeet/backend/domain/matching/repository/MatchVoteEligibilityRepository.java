package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchVoteEligibility;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchVoteEligibilityRepository extends JpaRepository<MatchVoteEligibility, Long> {
}
