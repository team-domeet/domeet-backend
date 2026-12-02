package com.domeet.backend.domain.user.repository;

import com.domeet.backend.domain.user.entity.UserProfile;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserProfileRepository extends JpaRepository<UserProfile, Long> {

	@Query(value = "SELECT EXISTS (SELECT 1 FROM regions WHERE code = :code AND is_active AND level = 'EUPMYEONDONG')",
			nativeQuery = true)
	boolean isActiveNeighborhood(String code);

	@Query(value = "SELECT count(*) FROM interests WHERE id IN (:ids) AND is_active", nativeQuery = true)
	long countActiveInterests(Set<Short> ids);
}
