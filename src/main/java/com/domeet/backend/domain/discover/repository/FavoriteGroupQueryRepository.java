package com.domeet.backend.domain.discover.repository;

import java.time.Instant;
import java.sql.Timestamp;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class FavoriteGroupQueryRepository {

	private final JdbcClient jdbc;

	public FavoriteGroupQueryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<FavoriteGroupRow> findActiveFavorites(long userId, Cursor cursor, int limit) {
		String sql = """
				SELECT g.id AS group_id, g.name, g.profile_image_key, g.region_code, r.name AS region_name,
					COUNT(DISTINCT CASE WHEN m.left_at IS NULL AND u.status='ACTIVE' THEN u.id END)::integer AS member_count,
					favorite.created_at AS favorited_at
				FROM favorite_groups favorite
				JOIN groups g ON g.id=favorite.group_id AND g.status='ACTIVE'
				JOIN regions r ON r.code=g.region_code
				LEFT JOIN group_members m ON m.group_id=g.id
				LEFT JOIN users u ON u.id=m.user_id
				WHERE favorite.user_id=:userId
				""" + (cursor == null ? "" : " AND (favorite.created_at, favorite.group_id) < (:createdAt, :groupId) ") + """
				GROUP BY g.id, r.code, favorite.created_at, favorite.group_id
				ORDER BY favorite.created_at DESC, favorite.group_id DESC
				LIMIT :limit
				""";
		var query = jdbc.sql(sql).param("userId", userId).param("limit", limit);
		if (cursor != null) {
			query = query.param("createdAt", Timestamp.from(cursor.createdAt())).param("groupId", cursor.groupId());
		}
		return query.query((rs, rowNum) -> new FavoriteGroupRow(rs.getLong("group_id"), rs.getString("name"),
				rs.getString("profile_image_key"), rs.getString("region_code"), rs.getString("region_name"),
				rs.getInt("member_count"), rs.getTimestamp("favorited_at").toInstant())).list();
	}

	public record Cursor(Instant createdAt, long groupId) {
	}

	public record FavoriteGroupRow(long groupId, String name, String profileImageKey, String regionCode,
			String regionName, int memberCount, Instant favoritedAt) {
	}
}
