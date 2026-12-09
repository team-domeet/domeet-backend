package com.domeet.backend.domain.matching.repository;

import com.domeet.backend.domain.matching.entity.MatchSuccessEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MatchSuccessEventRepository extends JpaRepository<MatchSuccessEvent, Long> {
	boolean existsByMatchRequestIdAndEventType(long matchRequestId, String eventType);
}
