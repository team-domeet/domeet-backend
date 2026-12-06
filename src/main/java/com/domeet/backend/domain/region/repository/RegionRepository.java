package com.domeet.backend.domain.region.repository;

import com.domeet.backend.domain.region.entity.Region;
import org.springframework.data.repository.Repository;

public interface RegionRepository extends Repository<Region, String> {
	boolean existsByCodeAndActiveTrueAndLevel(String code, String level);
}
