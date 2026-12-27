package com.domeet.backend.domain.group.repository;

import com.domeet.backend.domain.group.enums.GroupGenderFilter;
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

	public RegionSelection resolveRegionSelection(List<String> regionCodes) {
		if (regionCodes.isEmpty()) {
			return new RegionSelection(true, null);
		}
		var selected = jdbc.sql("SELECT code, level FROM regions WHERE code IN (:codes) AND is_active=true")
				.param("codes", regionCodes).query((rs, rowNum) -> new RegionRow(rs.getString("code"), rs.getString("level"))).list();
		if (selected.size() != regionCodes.size()) {
			return new RegionSelection(false, null);
		}
		String singleDong = selected.size() == 1 && "EUPMYEONDONG".equals(selected.getFirst().level())
				? selected.getFirst().code() : null;
		return new RegionSelection(true, singleDong);
	}

	public List<String> findActiveDongCodes(List<String> codes) {
		if (codes.isEmpty()) {
			return List.of();
		}
		return jdbc.sql("SELECT code FROM regions WHERE code IN (:codes) AND is_active=true AND level='EUPMYEONDONG'")
				.param("codes", codes).query(String.class).list();
	}

	public List<String> findAdjacentRegionCodes(String code) {
		return jdbc.sql("""
				SELECT adjacent_region_code FROM region_adjacencies WHERE region_code = :code
				UNION ALL
				SELECT region_code FROM region_adjacencies WHERE adjacent_region_code = :code
				""").param("code", code).query(String.class).list();
	}

	public List<GroupCardRow> findCards(String name, List<String> regionCodes, String preferredRegionCode,
			GroupGenderFilter gender, List<Short> interestIds, Short minAge, Short maxAge, Cursor cursor) {
		boolean searching = name != null && !name.isBlank();
		String priorityExpression = "0";
		if (searching) {
			priorityExpression = """
					CASE WHEN lower(g.name) = lower(:name) THEN 0
					     WHEN position(lower(:name) in lower(g.name)) > 0 THEN 1
					     ELSE 2 END
					""";
		} else if (preferredRegionCode != null) {
			priorityExpression = "CASE WHEN g.region_code = :preferredRegion THEN 0 ELSE 1 END";
		}
		var sql = new StringBuilder();
		if (!regionCodes.isEmpty() && preferredRegionCode == null) {
			sql.append("""
					WITH RECURSIVE selected_regions(code) AS (
						SELECT code FROM regions WHERE code IN (:regionCodes) AND is_active=true
						UNION
						SELECT child.code FROM regions child JOIN selected_regions parent ON child.parent_code=parent.code
						WHERE child.is_active=true
					)
					""");
		}
		sql.append("""
				SELECT g.id, g.name, g.profile_image_key, g.region_code, r.name AS region_name,
					g.description, members.member_count, trunc(members.mean_age)::integer AS average_age,
					members.photo_keys,
					COALESCE(interest_data.interests, '[]'::jsonb)::text AS interests,
					g.created_at,
				""").append(priorityExpression).append(" AS sort_priority ").append("""
				FROM groups g
				JOIN regions r ON r.code=g.region_code
				CROSS JOIN LATERAL (
					SELECT count(*)::integer AS member_count,
						CASE WHEN count(u.birth_year) = count(*) THEN
							avg(extract(year FROM statement_timestamp() AT TIME ZONE 'Asia/Seoul') - u.birth_year)
						END AS mean_age,
						CASE WHEN count(p.gender) <> count(*) THEN 'UNKNOWN'
							WHEN count(DISTINCT p.gender) > 1 THEN 'MIXED'
							ELSE min(p.gender) END AS composition,
						COALESCE((array_agg(p.profile_image_key ORDER BY m.joined_at, m.id)
							FILTER (WHERE p.profile_image_key IS NOT NULL))[1: 3], ARRAY[]::varchar[]) AS photo_keys
					FROM group_members m JOIN users u ON u.id=m.user_id AND u.status='ACTIVE'
					LEFT JOIN user_profiles p ON p.user_id=m.user_id
					WHERE m.group_id=g.id AND m.left_at IS NULL
				) members
				LEFT JOIN LATERAL (
					SELECT jsonb_agg(jsonb_build_object('id', i.id, 'name', i.name) ORDER BY i.id) AS interests
				""");
		if (searching) {
			sql.append(", bool_or(position(lower(:name) in lower(i.name)) > 0) AS matches_keyword ");
		}
		sql.append("""
					FROM group_interests gi JOIN interests i ON i.id=gi.interest_id AND i.is_active=true
					WHERE gi.group_id=g.id
				) interest_data ON TRUE
				WHERE g.status='ACTIVE' AND g.discovery_hidden=false
				""");
		if (searching) {
			sql.append(" AND (position(lower(:name) in lower(g.name)) > 0 OR interest_data.matches_keyword)");
		}
		if (!regionCodes.isEmpty()) {
			sql.append(preferredRegionCode == null ? " AND g.region_code IN (SELECT code FROM selected_regions)"
					: " AND g.region_code IN (:regionCodes)");
		}
		if (gender != GroupGenderFilter.ALL) {
			sql.append(" AND members.composition = :gender");
		}
		if (!interestIds.isEmpty()) {
			sql.append(" AND EXISTS (SELECT 1 FROM group_interests match_interest JOIN interests active_interest ON active_interest.id=match_interest.interest_id AND active_interest.is_active=true WHERE match_interest.group_id=g.id AND match_interest.interest_id IN (:interestIds))");
		}
		if (minAge != null) {
			sql.append(" AND members.mean_age >= :minAge");
			if (maxAge < 60) {
				sql.append(" AND members.mean_age <= :maxAge");
			}
		}
		if (cursor != null) {
			sql.append(" AND (").append(priorityExpression).append(" > :sortPriority OR (")
					.append(priorityExpression).append(" = :sortPriority AND (g.created_at < :createdAt OR (g.created_at = :createdAt AND g.id < :id))))");
		}
		sql.append(" ORDER BY sort_priority, g.created_at DESC, g.id DESC LIMIT 21");
		var query = jdbc.sql(sql.toString());
		if (searching) {
			query = query.param("name", name.trim());
		}
		if (!regionCodes.isEmpty()) {
			query = query.param("regionCodes", regionCodes);
		}
		if (preferredRegionCode != null) {
			query = query.param("preferredRegion", preferredRegionCode);
		}
		if (gender != GroupGenderFilter.ALL) {
			query = query.param("gender", gender.name());
		}
		if (!interestIds.isEmpty()) {
			query = query.param("interestIds", interestIds);
		}
		if (minAge != null) {
			query = query.param("minAge", minAge);
			if (maxAge < 60) query = query.param("maxAge", maxAge);
		}
		if (cursor != null) {
			query = query.param("sortPriority", cursor.sortPriority())
					.param("createdAt", java.sql.Timestamp.from(cursor.createdAt())).param("id", cursor.id());
		}
		return query.query((rs, rowNum) -> new GroupCardRow(rs.getLong("id"), rs.getString("name"),
				rs.getString("profile_image_key"), rs.getString("region_code"), rs.getString("region_name"),
				rs.getInt("member_count"), rs.getString("interests"), rs.getTimestamp("created_at").toInstant(),
				rs.getInt("sort_priority"), rs.getString("description"), rs.getObject("average_age", Integer.class),
				List.of((String[]) rs.getArray("photo_keys").getArray()))).list();
	}

	public void recordView(long userId, long groupId, Instant viewedAt) {
		jdbc.sql("""
				INSERT INTO recent_group_views(user_id, group_id, viewed_at) VALUES (:userId, :groupId, :viewedAt)
				ON CONFLICT (user_id, group_id) DO UPDATE SET viewed_at=excluded.viewed_at
			""").param("userId", userId).param("groupId", groupId).param("viewedAt", java.sql.Timestamp.from(viewedAt)).update();
		jdbc.sql("""
				DELETE FROM recent_group_views WHERE user_id=:userId
				AND group_id IN (SELECT group_id FROM recent_group_views WHERE user_id=:userId
				ORDER BY viewed_at DESC, group_id DESC OFFSET 30)
				""").param("userId", userId).update();
	}

	public int deleteExpiredViews(Instant cutoff, int batchSize) {
		return jdbc.sql("""
				WITH expired AS (
					SELECT user_id, group_id FROM recent_group_views WHERE viewed_at <= :cutoff
					ORDER BY viewed_at, user_id, group_id LIMIT :batchSize FOR UPDATE SKIP LOCKED
				)
				DELETE FROM recent_group_views views USING expired
				WHERE views.user_id=expired.user_id AND views.group_id=expired.group_id
				""").param("cutoff", java.sql.Timestamp.from(cutoff)).param("batchSize", batchSize).update();
	}

	public record Cursor(Instant createdAt, long id, int sortPriority) {
	}

	public record GroupCardRow(long id, String name, String profileImageKey, String regionCode, String regionName,
			int memberCount, String interests, Instant createdAt, int sortPriority,
			String description, Integer averageAge, List<String> memberProfileImageKeys) {
	}

	public record RegionRow(String code, String level) {
	}

	public record RegionSelection(boolean valid, String singleDongCode) {
	}
}
