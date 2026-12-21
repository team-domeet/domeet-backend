package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.service.DevelopmentGroupIntegrations;
import com.domeet.backend.domain.group.service.ProductionGroupIntegrations;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import java.util.UUID;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GroupCreationDefaultProfilePostgresTests extends GroupTestSupport {
	@TempDir static Path photoDirectory;

	@DynamicPropertySource
	static void photoStorage(DynamicPropertyRegistry registry) {
		registry.add("domeet.signup.photo-directory", () -> photoDirectory.toString());
	}

	@Autowired
	private ApplicationContext context;

	@Test
	void defaultProfileRequiresCompletedProfileAndCreatesGroupWithPhoto() throws Exception {
		assertTrue(context.getBeansOfType(DevelopmentGroupIntegrations.class).isEmpty());
		assertEquals(1, context.getBeansOfType(ProductionGroupIntegrations.class).size());
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("GROUP_CREATION_FORBIDDEN"));
		assertEquals(0, groupCount());
		jdbc.sql("""
				INSERT INTO user_profiles(user_id,nickname,profile_image_key,gender,region_code,updated_at)
				VALUES (900000001,'member1','fixture','MALE','test-g34-dong',now()),
				       (900000002,'member2','fixture','MALE','test-g34-dong',now())
				""").update();
		String owner = "Bearer " + sessions.issue(900000001).accessToken();
		String viewer = "Bearer " + sessions.issue(900000002).accessToken();
		var png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "png", png);
		var file = new MockMultipartFile("photo", "photo.png", "image/png", png.toByteArray());
		var upload = mvc.perform(multipart("/api/v1/groups/photos").file(file).header("Authorization", owner))
				.andExpect(status().isCreated()).andReturn().getResponse();
		String key = JsonMapper.shared().readTree(upload.getContentAsString()).path("profileImageKey").asString();
		var input = payload();
		input.put("profileImageKey", key);
		request(900000002, UUID.randomUUID().toString(), input).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_GROUP_PHOTO"));
		String requestKey = UUID.randomUUID().toString();
		var response = request(900000001, requestKey, input).andExpect(status().isCreated()).andReturn().getResponse();
		long groupId = JsonMapper.shared().readTree(response.getContentAsString()).path("id").asLong();
		request(900000001, requestKey, input).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(groupId));
		assertEquals(1, groupCount());
		mvc.perform(get("/api/v1/groups/{id}/photo", groupId)).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/groups/{id}/photo", groupId).header("Authorization", viewer))
				.andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
		mvc.perform(post("/api/v1/groups/{id}/reports", groupId).header("Authorization", viewer)
				.contentType("application/json").content("{\"reason\":\"SPAM\"}")).andExpect(status().isCreated());
		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM report_evidence_images i JOIN report_evidence e ON e.id=i.evidence_id
				JOIN reports r ON r.id=e.report_id WHERE r.target_id=:id AND r.target_type='GROUP'
				""").param("id", groupId).query(Integer.class).single());
		jdbc.sql("UPDATE groups SET status='DISBANDED',disbanded_at=now() WHERE id=:id").param("id", groupId).update();
		mvc.perform(get("/api/v1/groups/{id}/photo", groupId).header("Authorization", viewer))
				.andExpect(status().isNotFound());
	}
}
