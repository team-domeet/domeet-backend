package com.domeet.backend.domain.interest.repository;

import com.domeet.backend.domain.interest.entity.Interest;
import java.util.Set;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface InterestRepository extends Repository<Interest, Short> {
	@Query("select count(i) from Interest i where i.id in :ids and i.active = true")
	long countActiveInterests(Set<Short> ids);
}
