package com.domeet.backend.domain.discover.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.discover.entity.FavoriteGroup;
import com.domeet.backend.domain.discover.repository.FavoriteGroupRepository;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DiscoverService {
	private static final int MAX_FAVORITE_GROUPS = 100;

	private final LoginSessionService sessions;
	private final UserRepository users;
	private final GroupRepository groups;
	private final FavoriteGroupRepository favorites;

	public DiscoverService(LoginSessionService sessions, UserRepository users, GroupRepository groups,
			FavoriteGroupRepository favorites) {
		this.sessions = sessions;
		this.users = users;
		this.groups = groups;
		this.favorites = favorites;
	}

	@Transactional
	public void favorite(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		sessions.requireActiveMember(authorization);
		groups.lockByIdAndStatus(groupId, GroupStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.GROUP_NOT_FOUND));

		if (favorites.existsByUserIdAndGroupId(userId, groupId)) {
			return;
		}
		if (favorites.countByUserId(userId) >= MAX_FAVORITE_GROUPS) {
			throw new CustomException(ErrorCode.FAVORITE_GROUP_LIMIT_EXCEEDED);
		}
		favorites.saveAndFlush(new FavoriteGroup(userId, groupId));
	}

	@Transactional
	public void unfavorite(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		users.lockById(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
				.orElseThrow(() -> new CustomException(ErrorCode.INVALID_ACCESS_TOKEN));
		sessions.requireActiveMember(authorization);
		favorites.deleteByUserIdAndGroupId(userId, groupId);
	}
}
