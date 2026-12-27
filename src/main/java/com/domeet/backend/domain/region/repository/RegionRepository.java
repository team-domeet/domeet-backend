package com.domeet.backend.domain.region.repository;

import com.domeet.backend.domain.region.entity.Region;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface RegionRepository extends Repository<Region, String> {
	@Query(value = """
			SELECT r.code, r.level, r.parent_code AS parentCode, p.parent_code AS grandparentCode
			FROM regions r LEFT JOIN regions p ON p.code=r.parent_code
			WHERE r.is_active AND r.code IN (:codes)
			""", nativeQuery = true)
	List<SelectionRow> findActiveSelection(Set<String> codes);

	interface SelectionRow {
		String getCode();
		String getLevel();
		String getParentCode();
		String getGrandparentCode();
	}

	boolean existsByCodeAndActiveTrueAndLevel(String code, String level);

	@Query(value = """
			SELECT r.code, concat_ws(' ', s.name, p.name, r.name) AS name, r.parent_code AS parentCode, r.level
			FROM regions r LEFT JOIN regions p ON p.code=r.parent_code
			LEFT JOIN regions s ON s.code=p.parent_code
			WHERE r.is_active ORDER BY name, r.code
			""", nativeQuery = true)
	List<HierarchyRow> findActiveHierarchy();

	@Query(value = """
			SELECT r.code, r.name, r.level, r.parent_code AS parentCode,
				concat_ws(' ', s.name, p.name, r.name) AS fullName,
				b.longitude, b.latitude, b.version
			FROM regions r JOIN region_boundaries b ON b.code = r.code
			LEFT JOIN regions p ON p.code = r.parent_code
			LEFT JOIN regions s ON s.code = p.parent_code
			WHERE r.is_active AND (p.is_active OR p.code IS NULL) AND (s.is_active OR s.code IS NULL)
				AND (r.parent_code = :parentCode OR (:parentCode = '' AND (:keyword <> '' OR r.parent_code IS NULL)))
				AND (:keyword = '' OR position(:keyword IN concat_ws(' ', s.name, p.name, r.name)) > 0)
			ORDER BY r.code
			""", nativeQuery = true)
	List<MapRow> findMapRegions(String parentCode, String keyword);

	@Query(value = """
			SELECT EXISTS(SELECT 1 FROM regions r JOIN region_boundaries b ON b.code=r.code
				LEFT JOIN regions p ON p.code=r.parent_code
				LEFT JOIN regions s ON s.code=p.parent_code
				WHERE r.code=:code AND r.is_active AND (p.is_active OR p.code IS NULL) AND (s.is_active OR s.code IS NULL))
			""", nativeQuery = true)
	boolean existsActiveBoundary(String code);

	@Query(value = """
			SELECT CAST(b.geometry AS text) AS geometry, b.version
			FROM region_boundaries b JOIN regions r ON r.code=b.code
			LEFT JOIN regions p ON p.code=r.parent_code
			LEFT JOIN regions s ON s.code=p.parent_code
			WHERE b.code=:code AND r.is_active AND (p.is_active OR p.code IS NULL) AND (s.is_active OR s.code IS NULL)
			""", nativeQuery = true)
	Optional<BoundaryRow> findBoundary(String code);

	@Query(value = """
			SELECT r.code, r.name, r.level, r.parent_code AS parentCode,
				concat_ws(' ', s.name, p.name, r.name) AS fullName,
				b.longitude, b.latitude, b.version, CAST(b.geometry AS text) AS geometry
			FROM region_boundaries b JOIN regions r ON r.code=b.code
			JOIN regions p ON p.code=r.parent_code AND p.is_active
			JOIN regions s ON s.code=p.parent_code AND s.is_active
			WHERE r.level='EUPMYEONDONG' AND r.is_active AND b.bounds @> point(:longitude, :latitude)
			ORDER BY r.code
			""", nativeQuery = true)
	List<CandidateRow> findPointCandidates(double longitude, double latitude);

	interface MapRow extends HierarchyRow {
		String getFullName();
		double getLongitude();
		double getLatitude();
		LocalDate getVersion();
	}

	interface BoundaryRow {
		String getGeometry();
		LocalDate getVersion();
	}

	interface CandidateRow extends MapRow, BoundaryRow {
	}

	interface HierarchyRow {
		String getCode();
		String getName();
		String getParentCode();
		String getLevel();
	}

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
