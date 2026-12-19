package com.domeet.backend.domain.discover.service;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.discover.entity.FavoriteGroup;
import com.domeet.backend.domain.discover.repository.FavoriteGroupQueryRepository;
import com.domeet.backend.domain.discover.repository.FavoriteGroupRepository;
import com.domeet.backend.domain.group.enums.GroupStatus;
import com.domeet.backend.domain.group.repository.GroupRepository;
import com.domeet.backend.domain.user.enums.UserStatus;
import com.domeet.backend.domain.user.repository.UserRepository;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import com.domeet.backend.global.persistence.DatabaseClock;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DiscoverService {
	private static final int MAX_FAVORITE_GROUPS = 100;
	private static final int FAVORITE_GROUP_PAGE_SIZE = 20;

	private final LoginSessionService sessions;
	private final UserRepository users;
	private final GroupRepository groups;
	private final FavoriteGroupRepository favorites;
	private final FavoriteGroupQueryRepository favoriteQueries;
	private final DatabaseClock clock;

	public DiscoverService(LoginSessionService sessions, UserRepository users, GroupRepository groups,
			FavoriteGroupRepository favorites, FavoriteGroupQueryRepository favoriteQueries, DatabaseClock clock) {
		this.sessions = sessions;
		this.users = users;
		this.groups = groups;
		this.favorites = favorites;
		this.favoriteQueries = favoriteQueries;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<RecentGroupItem> listRecentGroups(String authorization) {
		long userId = sessions.requireActiveMember(authorization);
		return groups.findRecentGroups(userId, clock.statementTime().minus(Duration.ofDays(30))).stream()
				.map(row -> new RecentGroupItem(row.getGroupId(), row.getName(), row.getProfileImageKey(),
						new Region(row.getRegionCode(), row.getRegionName()), row.getMemberCount(), row.getViewedAt()))
				.toList();
	}

	@Transactional
	public void deleteRecentGroup(String authorization, long groupId) {
		long userId = sessions.requireActiveMember(authorization);
		if (groupId <= 0) throw new CustomException(ErrorCode.INVALID_REQUEST);
		groups.deleteRecentGroup(userId, groupId);
	}

	public record RecentGroupItem(long groupId, String name, String profileImageKey, Region region,
			int memberCount, Instant viewedAt) {
	}

	@Transactional(readOnly = true)
	public FavoriteGroupPage listFavorites(String authorization, String cursorValue) {
		long userId = sessions.requireActiveMember(authorization);
		var cursor = decodeCursor(cursorValue);
		var rows = favoriteQueries.findActiveFavorites(userId, cursor, FAVORITE_GROUP_PAGE_SIZE + 1);
		boolean hasNext = rows.size() > FAVORITE_GROUP_PAGE_SIZE;
		var visible = rows.stream().limit(FAVORITE_GROUP_PAGE_SIZE).toList();
		String nextCursor = hasNext ? encodeCursor(visible.getLast()) : null;
		var groups = visible.stream().map(row -> new FavoriteGroupItem(row.groupId(), row.name(), row.profileImageKey(),
				new Region(row.regionCode(), row.regionName()), row.memberCount(), row.favoritedAt())).toList();
		return new FavoriteGroupPage(groups, nextCursor);
	}

	private FavoriteGroupQueryRepository.Cursor decodeCursor(String value) {
		if (value == null) {
			return null;
		}
		try {
			if (value.isEmpty() || value.length() > 256) {
				throw new IllegalArgumentException();
			}
			String decoded = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
			String[] fields = decoded.split("\\|", -1);
			if (fields.length != 2) {
				throw new IllegalArgumentException();
			}
			var cursor = new FavoriteGroupQueryRepository.Cursor(Instant.parse(fields[0]), Long.parseLong(fields[1]));
			if (cursor.groupId() <= 0 || !encodeCursor(cursor.createdAt(), cursor.groupId()).equals(value)) {
				throw new IllegalArgumentException();
			}
			return cursor;
		} catch (RuntimeException exception) {
			throw new CustomException(ErrorCode.INVALID_REQUEST);
		}
	}

	private String encodeCursor(FavoriteGroupQueryRepository.FavoriteGroupRow row) {
		return encodeCursor(row.favoritedAt(), row.groupId());
	}

	private String encodeCursor(Instant createdAt, long groupId) {
		return Base64.getUrlEncoder().withoutPadding()
				.encodeToString((createdAt + "|" + groupId).getBytes(StandardCharsets.UTF_8));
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

	public record FavoriteGroupPage(List<FavoriteGroupItem> groups, String nextCursor) {
	}

	public record FavoriteGroupItem(long groupId, String name, String profileImageKey, Region region,
			int memberCount, java.time.Instant favoritedAt) {
	}

	public record Region(String code, String name) {
	}
}
