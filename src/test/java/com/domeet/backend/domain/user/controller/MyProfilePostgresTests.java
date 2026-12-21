package com.domeet.backend.domain.user.controller;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import com.domeet.backend.domain.user.service.AccountWithdrawalService;
import jakarta.persistence.EntityManager;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.nio.file.Files;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {
		"DOMEET_ACCESS_TOKEN_SECRET=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
		"DOMEET_SIGNUP_TOKEN_SECRET=AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE="
})
@AutoConfigureMockMvc
@Transactional
class MyProfilePostgresTests {
	private static final String PATH = "/api/v1/users/me/profile";
	@Autowired private MockMvc mvc;
	@Autowired private JdbcClient jdbc;
	@Autowired private LoginSessionService sessions;
	@Autowired private SignupTokenIssuer signupTokens;
	@Autowired private AccountWithdrawalService withdrawal;
	@Autowired private EntityManager entityManager;

	@TempDir static Path photoDirectory;

	@DynamicPropertySource
	static void photoStorage(DynamicPropertyRegistry registry) {
		registry.add("domeet.signup.photo-directory", () -> photoDirectory.toString());
	}

	@Test
	void returnsOnlyTheAuthenticatedMembersScreenFields() throws Exception {
		long viewer = createUser();
		long other = createUser();
		jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('test-profile-dong','Test neighborhood','EUPMYEONDONG',false)").update();
		jdbc.sql("INSERT INTO interests (id,name,display_order,is_active) VALUES (31800,'Second',2,false),(31801,'First',1,true)").update();
		saveProfile(viewer, "viewer");
		saveProfile(other, "other");
		jdbc.sql("INSERT INTO user_interests (user_id,interest_id) VALUES (:user,31800),(:user,31801)")
				.param("user", viewer).update();
		String authorization = authorization(viewer);
		mvc.perform(get(PATH).param("userId", Long.toString(other)).header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.nickname").value("viewer"))
				.andExpect(jsonPath("$.profileImageKey").value("profile/viewer.png"))
				.andExpect(jsonPath("$.bio").value("my bio"))
				.andExpect(jsonPath("$.region.code").value("test-profile-dong"))
				.andExpect(jsonPath("$.region.name").value("Test neighborhood"))
				.andExpect(jsonPath("$.interests[0].id").value(31801))
				.andExpect(jsonPath("$.interests[1].name").value("Second"))
				.andExpect(jsonPath("$.gender").doesNotExist())
				.andExpect(jsonPath("$.birthYear").doesNotExist())
				.andExpect(jsonPath("$.verifiedIdentityKey").doesNotExist());
		mvc.perform(get(PATH + "/edit-details").param("userId", Long.toString(other)).header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.profile.nickname").value("viewer"))
				.andExpect(jsonPath("$.profile.interests[0].id").value(31801))
				.andExpect(jsonPath("$.gender").value("FEMALE"))
				.andExpect(jsonPath("$.birthYear").value(1999))
				.andExpect(jsonPath("$.verifiedIdentityKey").doesNotExist());
	}

	@Test
	void distinguishesMissingAuthenticationIncompleteSignupAndMissingProfile() throws Exception {
		mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
		mvc.perform(get(PATH + "/edit-details")).andExpect(status().isUnauthorized());
		String token = signupTokens.issue(SocialProvider.GOOGLE, "test-profile-new-signup");
		mvc.perform(get(PATH).header("Authorization", "Bearer " + token))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PROFILE_SIGNUP_REQUIRED"));
		mvc.perform(get(PATH + "/edit-details").header("Authorization", "Bearer " + token))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PROFILE_SIGNUP_REQUIRED"));
		mvc.perform(get(PATH).header("Authorization", authorization(createUser())))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_PROFILE_NOT_FOUND"));
		mvc.perform(get(PATH + "/edit-details").header("Authorization", authorization(createUser())))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("USER_PROFILE_NOT_FOUND"));
	}

	@Test
	void updatesScreenFieldsAndRejectsDuplicateInterestsWithoutChangingProfile() throws Exception {
		long viewer = createUser();
		jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('test-profile-dong','Old','EUPMYEONDONG',true),('test-new-dong','New','EUPMYEONDONG',true)").update();
		jdbc.sql("INSERT INTO interests (id,name,display_order,is_active) VALUES (31800,'Old',2,true),(31801,'New',1,true)").update();
		saveProfile(viewer, "viewer");
		jdbc.sql("INSERT INTO user_interests (user_id,interest_id) VALUES (:user,31800)").param("user", viewer).update();
		String authorization = authorization(viewer);
		String body = """
				{"nickname":"edited","gender":"MALE","regionCode":"test-new-dong","bio":"edited bio","interestIds":[31801]}
				""";
		mvc.perform(put(PATH + "/edit-details").contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		mvc.perform(put(PATH + "/edit-details").header("Authorization", authorization)
						.contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.profile.nickname").value("edited"))
				.andExpect(jsonPath("$.profile.profileImageKey").value("profile/viewer.png"))
				.andExpect(jsonPath("$.profile.bio").value("edited bio"))
				.andExpect(jsonPath("$.profile.region.code").value("test-new-dong"))
				.andExpect(jsonPath("$.profile.interests.length()").value(1))
				.andExpect(jsonPath("$.profile.interests[0].id").value(31801))
				.andExpect(jsonPath("$.gender").value("MALE"))
				.andExpect(jsonPath("$.birthYear").value(1999));
		mvc.perform(put(PATH + "/edit-details").header("Authorization", authorization)
						.contentType(MediaType.APPLICATION_JSON)
						.content(body.replace("edited", "rejected").replace("[31801]", "[31801,31801]")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		mvc.perform(get(PATH).header("Authorization", authorization))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nickname").value("edited"));

		var png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "PNG", png);
		var invalid = new MockMultipartFile("photo", "image.jpg", "image/jpeg", png.toByteArray());
		mvc.perform(multipart(PATH + "/photos").file(invalid).header("Authorization", authorization))
				.andExpect(status().isBadRequest());
		var valid = new MockMultipartFile("photo", "image.png", "image/png", png.toByteArray());
		var upload = mvc.perform(multipart(PATH + "/photos").file(valid).header("Authorization", authorization))
				.andExpect(status().isCreated())
				.andReturn().getResponse();
		var photoId = JsonMapper.shared().readTree(upload.getContentAsString()).path("photoId").asString();
		mvc.perform(get(PATH).header("Authorization", authorization))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.profileImageKey").value("profile/viewer.png"));
		String withPhoto = body.strip().replace("}", ",\"photoId\":\"" + photoId + "\"}");
		long other = createUser();
		saveProfile(other, "other");
		mvc.perform(put(PATH + "/edit-details").header("Authorization", authorization(other))
						.contentType(MediaType.APPLICATION_JSON).content(withPhoto))
				.andExpect(status().isBadRequest());
		mvc.perform(put(PATH + "/edit-details").header("Authorization", authorization)
						.contentType(MediaType.APPLICATION_JSON).content(withPhoto))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.profile.profileImageKey").value(viewer + "/" + photoId + ".jpg"));
		mvc.perform(get(PATH + "/photo")).andExpect(status().isUnauthorized());
		mvc.perform(get(PATH + "/photo").header("Authorization", authorization(other)))
				.andExpect(status().isNotFound());
		mvc.perform(get(PATH + "/photo").header("Authorization", authorization).param("userId", Long.toString(other)))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(content().contentType(MediaType.IMAGE_JPEG))
				.andExpect(content().bytes(Files.readAllBytes(photoDirectory.resolve(viewer + "/" + photoId + ".jpg"))));
	}

	@Test
	void withdrawalRemovesPersonalDataAndInvalidatesEverySession() throws Exception {
		long member = createUser();
		jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES ('test-profile-dong','Test neighborhood','EUPMYEONDONG',true)").update();
		saveProfile(member, "withdrawal");
		jdbc.sql("INSERT INTO user_discover_filters(user_id,gender_filter,age_60_plus,updated_at) VALUES (:id,'ALL',false,now())")
				.param("id", member).update();
		jdbc.sql("INSERT INTO user_filter_regions(user_id,region_code) VALUES (:id,'test-profile-dong')")
				.param("id", member).update();
		jdbc.sql("UPDATE users SET verified_identity_key='withdrawal-test-key',verified_at=now() WHERE id=:id")
				.param("id", member).update();
		jdbc.sql("INSERT INTO social_accounts (user_id,provider,provider_user_id) VALUES (:id,'GOOGLE','withdrawal-test-social')")
				.param("id", member).update();
		long admin = jdbc.sql("INSERT INTO admin_accounts (user_id,role,is_active) VALUES (:id,'ADMIN',true) RETURNING id")
				.param("id", createUser()).query(Long.class).single();
		long sanction = jdbc.sql("""
				INSERT INTO user_sanctions (user_id,admin_id,type,status,reason,starts_at,created_at)
				VALUES (:member,:admin,'WARNING','ISSUED','test warning',now(),now()) RETURNING id
				""").param("member", member).param("admin", admin).query(Long.class).single();
		jdbc.sql("INSERT INTO sanction_appeal_identity_attempts (id,sanction_id,user_id,expires_at) VALUES (gen_random_uuid(),:sanction,:id,now()+interval '15 minutes')")
				.param("sanction", sanction).param("id", member).update();
		String firstDevice = authorization(member);
		String secondDevice = authorization(member);
		Path image = Files.createDirectories(photoDirectory.resolve(Long.toString(member))).resolve("test.jpg");
		Files.writeString(image, "test");

		mvc.perform(delete("/api/v1/users/me")).andExpect(status().isUnauthorized());
		mvc.perform(delete("/api/v1/users/me").header("Authorization", firstDevice))
				.andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(get(PATH + "/photo").header("Authorization", firstDevice)).andExpect(status().isUnauthorized());
		mvc.perform(get(PATH).header("Authorization", secondDevice)).andExpect(status().isUnauthorized());
		mvc.perform(delete("/api/v1/users/me").header("Authorization", firstDevice)).andExpect(status().isUnauthorized());
		assertThat(jdbc.sql("""
				SELECT status='WITHDRAWN' AND birth_year IS NULL AND verified_identity_key IS NULL
					AND verified_at IS NULL AND profile_photo_cleanup_pending
					AND NOT EXISTS (SELECT 1 FROM user_profiles WHERE user_id=:id)
					AND NOT EXISTS (SELECT 1 FROM user_discover_filters WHERE user_id=:id)
					AND NOT EXISTS (SELECT 1 FROM user_filter_regions WHERE user_id=:id)
					AND NOT EXISTS (SELECT 1 FROM social_accounts WHERE user_id=:id)
					AND NOT EXISTS (SELECT 1 FROM user_sessions WHERE user_id=:id)
					AND NOT EXISTS (SELECT 1 FROM sanction_appeal_identity_attempts WHERE user_id=:id)
					AND EXISTS (SELECT 1 FROM user_sanctions WHERE user_id=:id)
				FROM users WHERE id=:id
				""").param("id", member).query(Boolean.class).single()).isTrue();
		withdrawal.removeWithdrawnPhotos();
		entityManager.flush();
		assertThat(Files.exists(image)).isFalse();
		assertThat(jdbc.sql("SELECT profile_photo_cleanup_pending FROM users WHERE id=:id")
				.param("id", member).query(Boolean.class).single()).isFalse();
		long nextMember = createUser();
		assertThat(jdbc.sql("INSERT INTO social_accounts (user_id,provider,provider_user_id) VALUES (:id,'GOOGLE','withdrawal-test-social')")
				.param("id", nextMember).update()).isEqualTo(1);
	}

	private long createUser() {
		return jdbc.sql("INSERT INTO users (status,birth_year) VALUES ('ACTIVE',1999) RETURNING id").query(Long.class).single();
	}

	private void saveProfile(long userId, String nickname) {
		jdbc.sql("""
				INSERT INTO user_profiles (user_id,nickname,profile_image_key,gender,region_code,bio,updated_at)
				VALUES (:user,:nickname,:image,'FEMALE','test-profile-dong','my bio',statement_timestamp())
				""").param("user", userId).param("nickname", nickname).param("image", "profile/" + nickname + ".png").update();
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}
}
