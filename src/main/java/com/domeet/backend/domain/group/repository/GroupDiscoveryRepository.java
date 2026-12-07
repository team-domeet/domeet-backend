package com.domeet.backend.domain.group.repository;

import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class GroupDiscoveryRepository {

	private final JdbcClient jdbc;

	public GroupDiscoveryRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	public List<GroupCardRow> findCards(String name, List<String> regionCodes, Cursor cursor) {
		var sql = new StringBuilder("""
				SELECT g.id, g.name, g.profile_image_key, g.region_code, r.name AS region_name,
					COUNT(DISTINCT CASE WHEN m.left_at IS NULL AND u.status='ACTIVE' THEN u.id END)::integer AS member_count,
					COALESCE(interest_data.interests, '[]'::jsonb)::text AS interests,
					g.created_at
				FROM groups g
				JOIN regions r ON r.code=g.region_code
				LEFT JOIN group_members m ON m.group_id=g.id
				LEFT JOIN users u ON u.id=m.user_id
				LEFT JOIN LATERAL (
					SELECT jsonb_agg(jsonb_build_object('id', i.id, 'name', i.name) ORDER BY i.id) AS interests
					FROM group_interests gi JOIN interests i ON i.id=gi.interest_id AND i.is_active=true
					WHERE gi.group_id=g.id
				) interest_data ON TRUE
				WHERE g.status='ACTIVE'
				""");
		if (name != null && !name.isBlank()) {
			sql.append(" AND position(lower(:name) in lower(g.name)) > 0");
		}
		if (!regionCodes.isEmpty()) {
			sql.append(" AND g.region_code IN (:regionCodes)");
		}
		if (cursor != null) {
			sql.append(" AND (g.created_at < :createdAt OR (g.created_at = :createdAt AND g.id < :id))");
		}
		sql.append(" GROUP BY g.id, r.name, interest_data.interests ORDER BY g.created_at DESC, g.id DESC LIMIT 21");
		var query = jdbc.sql(sql.toString());
		if (name != null && !name.isBlank()) {
			query = query.param("name", name.trim());
		}
		if (!regionCodes.isEmpty()) {
			query = query.param("regionCodes", regionCodes);
		}
		if (cursor != null) {
			query = query.param("createdAt", java.sql.Timestamp.from(cursor.createdAt())).param("id", cursor.id());
		}
		return query.query((rs, rowNum) -> new GroupCardRow(rs.getLong("id"), rs.getString("name"),
				rs.getString("profile_image_key"), rs.getString("region_code"), rs.getString("region_name"),
				rs.getInt("member_count"), rs.getString("interests"), rs.getTimestamp("created_at").toInstant())).list();
	}

	public void recordView(long userId, long groupId, Instant viewedAt) {
		jdbc.sql("""
				INSERT INTO recent_group_views(user_id, group_id, viewed_at) VALUES (:userId, :groupId, :viewedAt)
				ON CONFLICT (user_id, group_id) DO UPDATE SET viewed_at=excluded.viewed_at
			""").param("userId", userId).param("groupId", groupId).param("viewedAt", java.sql.Timestamp.from(viewedAt)).update();
		var cutoff = java.sql.Timestamp.from(viewedAt.minusSeconds(30L * 24 * 60 * 60));
		jdbc.sql("""
				WITH expired AS (
					SELECT user_id, group_id FROM recent_group_views WHERE viewed_at < :cutoff
					ORDER BY viewed_at LIMIT 100
				)
				DELETE FROM recent_group_views views USING expired
				WHERE views.user_id=expired.user_id AND views.group_id=expired.group_id
				""").param("cutoff", cutoff).update();
		jdbc.sql("""
				DELETE FROM recent_group_views WHERE user_id=:userId
				AND group_id IN (SELECT group_id FROM recent_group_views WHERE user_id=:userId
				ORDER BY viewed_at DESC, group_id DESC OFFSET 30)
				""").param("userId", userId).update();
	}

	public record Cursor(Instant createdAt, long id) {
	}

	public record GroupCardRow(long id, String name, String profileImageKey, String regionCode, String regionName,
			int memberCount, String interests, Instant createdAt) {
	}
}
