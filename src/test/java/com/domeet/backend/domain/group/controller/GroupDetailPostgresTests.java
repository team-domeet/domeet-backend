package com.domeet.backend.domain.group.controller;

import java.util.Set;
import java.nio.file.Path;
import java.nio.file.Files;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.http.MediaType;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import java.util.UUID;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupDetailPostgresTests extends GroupTestSupport {

	@TempDir static Path photoDirectory;

	@DynamicPropertySource
	static void photoStorage(DynamicPropertyRegistry registry) {
		registry.add("domeet.signup.photo-directory", () -> photoDirectory.toString());
	}

	@Test
	void readsOnlyCurrentPublishedPhotosOfActiveGroupMembers() throws Exception {
		long groupId = createGroup(900000001);
		addMember(groupId, 900000002);
		String firstKey = "900000002/" + UUID.randomUUID() + ".jpg";
		String secondKey = "900000002/" + UUID.randomUUID() + ".jpg";
		Files.createDirectories(photoDirectory.resolve("900000002"));
		ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "JPEG", photoDirectory.resolve(firstKey).toFile());
		ImageIO.write(new BufferedImage(3, 3, BufferedImage.TYPE_INT_RGB), "JPEG", photoDirectory.resolve(secondKey).toFile());
		seedProfile(900000002, "member", firstKey, "FEMALE", null);
		String path = "/api/v1/groups/{groupId}/member-profile-photos";
		String token = "Bearer " + sessions.issue(900000003).accessToken();
		mvc.perform(get(path, groupId).param("key", firstKey)).andExpect(status().isUnauthorized());
		mvc.perform(get(path, groupId).param("key", firstKey).header("Authorization", token))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(content().contentType(MediaType.IMAGE_JPEG))
				.andExpect(content().bytes(Files.readAllBytes(photoDirectory.resolve(firstKey))));
		mvc.perform(get(path, groupId).param("key", secondKey).header("Authorization", token))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PROFILE_PHOTO_NOT_FOUND"));
		jdbc.sql("UPDATE user_profiles SET profile_image_key=:key WHERE user_id=900000002").param("key", secondKey).update();
		mvc.perform(get(path, groupId).param("key", firstKey).header("Authorization", token)).andExpect(status().isNotFound());
		mvc.perform(get(path, groupId).param("key", secondKey).header("Authorization", token))
				.andExpect(status().isOk()).andExpect(content().bytes(Files.readAllBytes(photoDirectory.resolve(secondKey))));
		mvc.perform(get(path, groupId).param("key", "../private.jpg").header("Authorization", token)).andExpect(status().isNotFound());
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=:id AND user_id=900000002")
				.param("id", groupId).update();
		mvc.perform(get(path, groupId).param("key", secondKey).header("Authorization", token)).andExpect(status().isNotFound());
		addMember(groupId, 900000002);
		jdbc.sql("UPDATE users SET status='WITHDRAWN' WHERE id=900000002").update();
		mvc.perform(get(path, groupId).param("key", secondKey).header("Authorization", token)).andExpect(status().isNotFound());
	}


	@Test
	void exposesOnlyPublicProfileFieldsToAnAuthenticatedNonMember() throws Exception {
		long groupId = createGroup(900000001);
		seedProfile(900000001, "leader", "profile/leader.jpg", "MALE", "public bio");
		seedProfile(900000002, "former", "profile/former.jpg", "FEMALE", null);
		addMember(groupId, 900000002);
		jdbc.sql("INSERT INTO user_interests (user_id,interest_id) VALUES (900000001,31001)").update();
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=:groupId AND user_id=900000002")
				.param("groupId", groupId).update();
		String path = "/api/v1/groups/{groupId}/member-profiles";
		String authorization = "Bearer " + sessions.issue(900000003).accessToken();

		mvc.perform(get(path, groupId)).andExpect(status().isUnauthorized());
		var response = mvc.perform(get(path, groupId).header("Authorization", authorization))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.members.length()").value(1))
				.andExpect(jsonPath("$.members[0].nickname").value("leader"))
				.andExpect(jsonPath("$.members[0].profileImageKey").value("profile/leader.jpg"))
				.andExpect(jsonPath("$.members[0].bio").value("public bio"))
				.andExpect(jsonPath("$.members[0].interests[0].id").value(31001))
				.andReturn().getResponse();
		var member = JsonMapper.shared().readTree(response.getContentAsString()).path("members").get(0);
		assertEquals(Set.of("nickname", "profileImageKey", "bio", "interests", "isLeader"), fieldNames(member));

		mvc.perform(get(path, Long.MAX_VALUE).header("Authorization", authorization))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"));
	}

	@Test
	void exposesOnlyOptedInFieldsAndUsesTheCurrentGroupLeader() throws Exception {
		long groupId = createGroup(900000001);
		seedProfile(900000001, "leader", "leader.jpg", "MALE", null);
		seedProfile(900000002, "member", "member.jpg", "FEMALE", null);
		addMember(groupId, 900000002);
		jdbc.sql("UPDATE users SET birth_year=2000 WHERE id=900000001").update();
		String owner = "Bearer " + sessions.issue(900000001).accessToken();
		String viewer = "Bearer " + sessions.issue(900000003).accessToken();
		String settings = "/api/v1/users/me/profile/visibility";
		String path = "/api/v1/groups/{groupId}/member-profiles";
		mvc.perform(get(settings)).andExpect(status().isUnauthorized());
		mvc.perform(get(settings).header("Authorization", owner)).andExpect(status().isOk())
				.andExpect(jsonPath("$.agePublic").value(false)).andExpect(jsonPath("$.genderPublic").value(false));
		mvc.perform(put(settings).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"agePublic\":true}")).andExpect(status().isBadRequest());
		String both = "{\"agePublic\":true,\"genderPublic\":true}";
		mvc.perform(put(settings).contentType(MediaType.APPLICATION_JSON).content(both))
				.andExpect(status().isUnauthorized());
		mvc.perform(put(settings).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"agePublic\":null,\"genderPublic\":true}")).andExpect(status().isBadRequest());
		String member = "Bearer " + sessions.issue(900000002).accessToken();
		mvc.perform(put(settings).header("Authorization", member).contentType(MediaType.APPLICATION_JSON)
				.content(both)).andExpect(status().isOk());
		mvc.perform(get(path, groupId).header("Authorization", viewer)).andExpect(status().isOk())
				.andExpect(jsonPath("$.members[1].age").doesNotHaveJsonPath())
				.andExpect(jsonPath("$.members[1].gender").value("FEMALE"))
				.andExpect(jsonPath("$.members[0].gender").doesNotHaveJsonPath());
		mvc.perform(put(settings).header("Authorization", member).contentType(MediaType.APPLICATION_JSON)
				.content("{\"agePublic\":false,\"genderPublic\":false}")).andExpect(status().isOk());
		int year = jdbc.sql("SELECT extract(year FROM statement_timestamp() AT TIME ZONE 'Asia/Seoul')::int")
				.query(Integer.class).single();
		for (boolean age : new boolean[]{true, false}) {
			for (boolean gender : new boolean[]{true, false}) {
				String body = "{\"agePublic\":" + age + ",\"genderPublic\":" + gender + "}";
				mvc.perform(put(settings).header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
						.content(body)).andExpect(status().isOk()).andExpect(content().json(body));
				mvc.perform(get(settings).header("Authorization", owner)).andExpect(content().json(body));
				var response = mvc.perform(get(path, groupId).header("Authorization", viewer))
						.andExpect(status().isOk()).andExpect(jsonPath("$.members[0].isLeader").value(true))
						.andExpect(jsonPath("$.members[1].isLeader").value(false))
						.andExpect(jsonPath("$.members[1].gender").doesNotHaveJsonPath())
						.andExpect(jsonPath("$.members[1].age").doesNotHaveJsonPath())
						.andExpect(jsonPath("$.members[0].birthYear").doesNotHaveJsonPath());
				response.andExpect(age ? jsonPath("$.members[0].age").value(year - 2000)
						: jsonPath("$.members[0].age").doesNotHaveJsonPath());
				response.andExpect(gender ? jsonPath("$.members[0].gender").value("MALE")
						: jsonPath("$.members[0].gender").doesNotHaveJsonPath());
			}
		}
	}

	@Test
	void returnsLatestActiveGroupDetailToAuthenticatedNonMember() throws Exception {
		long groupId = createGroup(900000001);
		seedProfile(900000001, "그룹장닉", "profile/leader.jpg", "MALE", "그룹장 비공개 소개");
		seedProfile(900000002, "멤버닉", "profile/member.jpg", "FEMALE", "멤버 비공개 소개");
		addMember(groupId, 900000002);
		jdbc.sql("UPDATE groups SET name='최신 그룹', description='최신 소개', profile_image_key='group/latest.jpg' WHERE id=:id")
				.param("id", groupId).update();
		jdbc.sql("UPDATE regions SET name='최신 테스트동' WHERE code='test-g34-dong'").update();
		jdbc.sql("UPDATE interests SET name='최신 관심2', display_order=1 WHERE id=31002").update();
		jdbc.sql("UPDATE interests SET name='최신 관심1', display_order=2 WHERE id=31001").update();

		var response = mvc.perform(get("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000003).accessToken()))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.id").value(groupId))
				.andExpect(jsonPath("$.name").value("최신 그룹"))
				.andExpect(jsonPath("$.profileImageKey").value("group/latest.jpg"))
				.andExpect(jsonPath("$.description").value("최신 소개"))
				.andExpect(jsonPath("$.region.code").value("test-g34-dong"))
				.andExpect(jsonPath("$.region.name").value("최신 테스트동"))
				.andExpect(jsonPath("$.interests.length()").value(2))
				.andExpect(jsonPath("$.interests[0].id").value(31002))
				.andExpect(jsonPath("$.interests[0].name").value("최신 관심2"))
				.andExpect(jsonPath("$.interests[1].id").value(31001))
				.andExpect(jsonPath("$.interests[1].name").value("최신 관심1"))
				.andExpect(jsonPath("$.members.length()").value(2))
				.andExpect(jsonPath("$.members[0].userId").doesNotExist())
				.andExpect(jsonPath("$.members[0].nickname").value("그룹장닉"))
				.andExpect(jsonPath("$.members[0].profileImageKey").value("profile/leader.jpg"))
				.andExpect(jsonPath("$.members[1].userId").doesNotExist())
				.andExpect(jsonPath("$.members[1].nickname").value("멤버닉"))
				.andExpect(jsonPath("$.memberCount").value(2))
				.andExpect(jsonPath("$.isFavorite").value(false))
				.andExpect(jsonPath("$.members[0].gender").doesNotExist())
				.andExpect(jsonPath("$.members[0].birthYear").doesNotExist())
				.andExpect(jsonPath("$.members[0].bio").doesNotExist())
				.andExpect(jsonPath("$.members[0].regionCode").doesNotExist())
				.andExpect(jsonPath("$.members[0].interests").doesNotExist())
				.andReturn().getResponse();

		JsonNode body = JsonMapper.shared().readTree(response.getContentAsString());
		assertEquals(Set.of("id", "name", "profileImageKey", "description", "region", "interests", "members", "memberCount", "isFavorite"),
				fieldNames(body));
		assertEquals(Set.of("nickname", "profileImageKey"), fieldNames(body.path("members").get(0)));
	}

	@Test
	void returnsFavoriteStateForTheAuthenticatedUserOnly() throws Exception {
		long groupId = seedGroup(900000001);
		jdbc.sql("INSERT INTO favorite_groups (user_id,group_id) VALUES (900000001,:groupId)").param("groupId", groupId).update();

		mvc.perform(get("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.isFavorite").value(true));

		mvc.perform(get("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000002).accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.isFavorite").value(false));
	}

	@Test
	void rejectsGroupDetailWithoutActiveSession() throws Exception {
		mvc.perform(get("/api/v1/groups/{groupId}", Long.MAX_VALUE))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("INVALID_ACCESS_TOKEN"));
	}

	@Test
	void returnsSameNotFoundForUnknownAndDisbandedGroups() throws Exception {
		long disbandedId = seedGroup(900000001);
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", disbandedId).update();
		String token = "Bearer " + sessions.issue(900000001).accessToken();

		String unknown = mvc.perform(get("/api/v1/groups/{groupId}", Long.MAX_VALUE).header("Authorization", token))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"))
				.andReturn().getResponse().getContentAsString();
		String disbanded = mvc.perform(get("/api/v1/groups/{groupId}", disbandedId).header("Authorization", token))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("GROUP_NOT_FOUND"))
				.andReturn().getResponse().getContentAsString();
		assertEquals(JsonMapper.shared().readTree(unknown), JsonMapper.shared().readTree(disbanded));
	}

	@Test
	void excludesLeftAndWithdrawnMembersFromMembersAndMemberCount() throws Exception {
		long groupId = createGroup(900000001);
		seedProfile(900000001, "활성닉", "profile/active.jpg", "FEMALE", null);
		seedProfile(900000002, "탈퇴닉", "profile/left.jpg", "MALE", null);
		seedProfile(900000003, "탈퇴회원닉", "profile/withdrawn.jpg", "MALE", null);
		addMember(groupId, 900000002);
		addMember(groupId, 900000003);
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(), leave_reason='LEFT' WHERE group_id=:groupId AND user_id=900000002")
				.param("groupId", groupId).update();
		jdbc.sql("UPDATE users SET status='WITHDRAWN' WHERE id=900000003").update();

		mvc.perform(get("/api/v1/groups/{groupId}", groupId)
				.header("Authorization", "Bearer " + sessions.issue(900000001).accessToken()))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.members.length()").value(1))
				.andExpect(jsonPath("$.members[0].userId").doesNotExist())
				.andExpect(jsonPath("$.memberCount").value(1));
	}

	private long createGroup(long userId) throws Exception {
		var response = request(userId, UUID.randomUUID().toString(), payload())
				.andExpect(status().isCreated()).andReturn().getResponse();
		return JsonMapper.shared().readTree(response.getContentAsString()).get("id").asLong();
	}

	private void seedProfile(long userId, String nickname, String imageKey, String gender, String bio) {
		jdbc.sql("""
				INSERT INTO user_profiles (user_id,nickname,profile_image_key,gender,region_code,bio,updated_at)
				VALUES (:userId,:nickname,:imageKey,:gender,'test-g34-dong',:bio,statement_timestamp())
				""")
				.param("userId", userId).param("nickname", nickname).param("imageKey", imageKey)
				.param("gender", gender).param("bio", bio).update();
	}

	private Set<String> fieldNames(JsonNode node) {
		Set<String> names = new TreeSet<>();
		node.propertyNames().forEach(names::add);
		return names;
	}
}
