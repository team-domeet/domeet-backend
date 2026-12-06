package com.domeet.backend.domain.group.controller;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001,900000002")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupCreationBoundaryPostgresTests extends GroupTestSupport {

	@ParameterizedTest
	@ValueSource(strings = {"", "no-uuid", "1-1-1-1-1", " 00000000-0000-0000-0000-000000000001"})
	void rejectsMalformedRequestKey(String key) throws Exception {
		request(900000001, key, payload()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
		assertEquals(0, groupCount());
	}

	@Test
	void rejectsMissingRequestKey() throws Exception {
		mvc.perform(post("/api/v1/groups").header("Authorization", "Bearer " + sessions.issue(900000001).accessToken())
				.contentType(MediaType.APPLICATION_JSON).content(JsonMapper.shared().writeValueAsString(payload())))
				.andExpect(status().isBadRequest());
	}

	@ParameterizedTest
	@ValueSource(strings = {"name", "description", "regionCode"})
	void rejectsNullByteRatherThanLeakingDatabaseFailure(String field) throws Exception {
		request(900000001, UUID.randomUUID().toString(), changed(field, "정상" + (char) 0))
				.andExpect(status().isBadRequest());
		assertEquals(0, groupCount());
	}

	@Test
	void acceptsTwoCodePointsAndRejectsTwentyOne() throws Exception {
		request(900000001, UUID.randomUUID().toString(), changed("name", "😀😀")).andExpect(status().isCreated());
		request(900000001, UUID.randomUUID().toString(), changed("name", "😀".repeat(21))).andExpect(status().isBadRequest());
	}

	@Test
	void rejectsNullInterestElement() throws Exception {
		request(900000001, UUID.randomUUID().toString(), changed("interestIds", Arrays.asList(31001, null)))
				.andExpect(status().isBadRequest());
	}

	@Test
	void rejectsInactiveAndNonNeighborhoodRegionAndInactiveInterest() throws Exception {
		jdbc.sql("UPDATE regions SET is_active=false WHERE code='test-g34-dong'").update();
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_GROUP_REGION"));
		jdbc.sql("UPDATE regions SET is_active=true, level='SIDO' WHERE code='test-g34-dong'").update();
		try {
			request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isBadRequest());
		} finally {
			jdbc.sql("UPDATE regions SET level='EUPMYEONDONG' WHERE code='test-g34-dong'").update();
		}
		jdbc.sql("UPDATE interests SET is_active=false WHERE id=31002").update();
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_GROUP_INTERESTS"));
	}

	@Test
	void allowsFifthMembershipThenRejectsSixth() throws Exception {
		seedMemberships(4);
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isCreated());
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("GROUP_MEMBERSHIP_LIMIT_EXCEEDED"));
	}

	@Test
	void excludesLeftMembershipsAndDisbandedLeadershipFromLimits() throws Exception {
		for (int i = 0; i < 3; i++) {
			long groupId = seedGroup(900000001);
			jdbc.sql("UPDATE groups SET status='DISBANDED',disbanded_at=statement_timestamp() WHERE id=:id").param("id", groupId).update();
		}
		seedMemberships(5);
		jdbc.sql("UPDATE group_members SET left_at=statement_timestamp(),leave_reason='LEFT' WHERE user_id=900000001").update();
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isCreated());
	}

	@Test
	void returnsOriginalReceiptAfterGroupAndMasterStateChange() throws Exception {
		String key = UUID.randomUUID().toString();
		String first = request(900000001, key, payload()).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		long id = JsonMapper.shared().readTree(first).get("id").asLong();
		addMember(id, 900000002);
		jdbc.sql("UPDATE groups SET name='새 그룹명',leader_user_id=900000002,status='DISBANDED',disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", id).update();
		jdbc.sql("DELETE FROM group_interests WHERE group_id=:id").param("id", id).update();
		jdbc.sql("UPDATE regions SET is_active=false WHERE code='test-g34-dong'").update();
		String replay = request(900000001, key, changed("interestIds", List.of(31002, 31001)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		assertEquals(first, replay);
		assertEquals(1, groupCount());
	}

	@ParameterizedTest
	@ValueSource(strings = {
			"{\"name\":true,\"regionCode\":\"test-g34-dong\",\"interestIds\":[31001]}",
			"{\"name\":\"우리 그룹\",\"regionCode\":\"test-g34-dong\",\"interestIds\":[31001.9]}",
			"{\"name\":\"우리 그룹\",\"regionCode\":\"test-g34-dong\",\"interestIds\":[\"31001\"]}",
			"{\"name\":\"우리 그룹\",\"description\":123,\"regionCode\":\"test-g34-dong\",\"interestIds\":[31001]}"
	})
	void rejectsScalarCoercionInsteadOfSilentlyChangingSubmittedData(String json) throws Exception {
		mvc.perform(post("/api/v1/groups").header("Authorization", "Bearer " + sessions.issue(900000001).accessToken())
				.header("Idempotency-Key", UUID.randomUUID().toString())
				.contentType(MediaType.APPLICATION_JSON).content(json))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("HTTP_400"));
		assertEquals(0, groupCount());
	}

	@ParameterizedTest
	@ValueSource(strings = {"\u00a0\u00a0", "\u2007\u2007", "\u202f\u202f", "\u0085\u0085"})
	void rejectsNamesContainingOnlyUnicodeSpaces(String name) throws Exception {
		request(900000001, UUID.randomUUID().toString(), changed("name", name)).andExpect(status().isBadRequest());
		assertEquals(0, groupCount());
	}

	@Test
	void unicodeEdgeSpacesShareTheSameNormalizedCreationReceipt() throws Exception {
		String key = UUID.randomUUID().toString();
		String first = request(900000001, key, changed("name", "\u00a0\u2007우리 그룹\u202f"))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String replay = request(900000001, key, payload()).andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		assertEquals(first, replay);
		assertEquals(1, groupCount());
	}

}
