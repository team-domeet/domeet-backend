package com.domeet.backend.domain.user.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProfileOptionsPostgresTests {

	@Autowired MockMvc mvc;
	@Autowired JdbcClient jdbc;

	@Test
	void servesSeededSignupInterestsInDisplayOrder() throws Exception {
		mvc.perform(get("/api/v1/users/profile-options"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.interests[?(@.id >= 30001 && @.id <= 30016)].name").value(
						org.hamcrest.Matchers.contains("맛집", "카페", "영화", "여행", "운동", "게임", "음악", "술자리",
								"전시", "독서", "캠핑", "스포츠", "요리", "사진", "반려동물", "노래방")));
	}

	@Test
	void servesActiveNeighborhoodsWithHierarchyAndActiveInterestsWithoutAuthentication() throws Exception {
		jdbc.sql("""
				INSERT INTO regions (code, name, level, is_active, parent_code) VALUES
				('opt-sido', 'Fixture Province', 'SIDO', true, null),
				('opt-city', 'Fixture City', 'SIGUNGU', true, 'opt-sido'),
				('opt-active', 'Fixture Dong', 'EUPMYEONDONG', true, 'opt-city'),
				('opt-inactive', 'Inactive Dong', 'EUPMYEONDONG', false, 'opt-city')
				""").update();
		jdbc.sql("""
				INSERT INTO interests (id, name, display_order, is_active) VALUES
				(32760, 'Fixture Active', 2, true), (32761, 'Fixture First', 1, true),
				(32762, 'Fixture Inactive', 0, false)
				""").update();
		mvc.perform(get("/api/v1/users/profile-options"))
				.andExpect(status().isOk())
				.andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.regions[?(@.code == 'opt-active')].name").value("Fixture Province Fixture City Fixture Dong"))
				.andExpect(jsonPath("$.regions[?(@.code == 'opt-inactive')]").isEmpty())
				.andExpect(jsonPath("$.regions[?(@.code == 'opt-city')]").isEmpty())
				.andExpect(jsonPath("$.interests[?(@.id == 32760)].name").value("Fixture Active"))
				.andExpect(jsonPath("$.interests[?(@.id == 32762)]").isEmpty());
	}
}
