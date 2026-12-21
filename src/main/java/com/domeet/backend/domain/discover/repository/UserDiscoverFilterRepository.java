package com.domeet.backend.domain.discover.repository;

import com.domeet.backend.domain.discover.entity.UserDiscoverFilter;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserDiscoverFilterRepository extends JpaRepository<UserDiscoverFilter, Long> {
}
