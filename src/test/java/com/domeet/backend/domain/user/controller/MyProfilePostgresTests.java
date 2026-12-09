package com.domeet.backend.domain.user.controller;

import com.domeet.backend.domain.auth.enums.SocialProvider;
import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.auth.service.SignupTokenIssuer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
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
