package com.domeet.backend.domain.discover.repository;

import com.domeet.backend.domain.discover.entity.FavoriteGroup;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FavoriteGroupRepository extends JpaRepository<FavoriteGroup, FavoriteGroup.Key> {
	boolean existsByUserIdAndGroupId(long userId, long groupId);

	long countByUserId(long userId);

	long deleteByUserIdAndGroupId(long userId, long groupId);

	long deleteByGroupId(long groupId);
}
