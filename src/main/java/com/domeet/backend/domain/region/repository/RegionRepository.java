package com.domeet.backend.domain.region.repository;

import com.domeet.backend.domain.region.entity.Region;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface RegionRepository extends Repository<Region, String> {
	boolean existsByCodeAndActiveTrueAndLevel(String code, String level);

	@Query(value = """
			select r.code as code, concat_ws(' ', s.name, p.name, r.name) as name
			from regions r
			left join regions p on p.code = r.parent_code
			left join regions s on s.code = p.parent_code
			where r.is_active and r.level = 'EUPMYEONDONG'
			order by name, r.code
			""", nativeQuery = true)
	List<NeighborhoodRow> findActiveNeighborhoods();

	interface NeighborhoodRow {
		String getCode();
		String getName();
	}
}
