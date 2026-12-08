package com.domeet.backend.domain.discover.repository;

import com.domeet.backend.domain.discover.entity.FavoriteGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface FavoriteGroupRepository extends JpaRepository<FavoriteGroup, FavoriteGroup.Key> {
	boolean existsByUserIdAndGroupId(long userId, long groupId);

	long countByUserId(long userId);

	long deleteByUserIdAndGroupId(long userId, long groupId);

	@Modifying
	@Query("delete from FavoriteGroup favorite where favorite.groupId = :groupId")
	int removeAllByGroupId(long groupId);
}
