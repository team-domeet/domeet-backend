package com.domeet.backend.domain.interest.repository;

import com.domeet.backend.domain.interest.entity.Interest;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface InterestRepository extends Repository<Interest, Short> {
	@Query("select count(i) from Interest i where i.id in :ids and i.active = true")
	long countActiveInterests(Set<Short> ids);

	@Query(value = """
			select i.id as id, i.name as name
			from group_interests gi join interests i on i.id = gi.interest_id
			where gi.group_id = :groupId
			order by i.display_order, i.id
			""", nativeQuery = true)
	List<InterestRow> findDetailsByGroupId(long groupId);

	interface InterestRow {
		Short getId();
		String getName();
	}

	@Query("select i.id as id, i.name as name from Interest i where i.active = true order by i.displayOrder, i.id")
	List<InterestRow> findActiveInterests();
}
