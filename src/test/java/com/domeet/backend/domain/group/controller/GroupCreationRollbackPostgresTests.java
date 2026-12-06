package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.service.DevelopmentGroupIntegrations;
import com.domeet.backend.global.exception.CustomException;
import com.domeet.backend.global.exception.ErrorCode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "domeet.group.mock.allowed-user-ids=900000001")
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class GroupCreationRollbackPostgresTests extends GroupTestSupport {

	@MockitoSpyBean
	private DevelopmentGroupIntegrations integrations;

	@Test
	void rollsBackGroupMembershipInterestsAndAdapterWritesThenAllowsRetry() throws Exception {
		String key = UUID.randomUUID().toString();
		doAnswer(invocation -> {
			long groupId = invocation.getArgument(0);
			assertEquals(2, jdbc.sql("SELECT count(*) FROM group_interests WHERE group_id=:id")
					.param("id", groupId).query(Integer.class).single());
			assertEquals(1, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:id")
					.param("id", groupId).query(Integer.class).single());
			jdbc.sql("UPDATE users SET status='WITHDRAWN' WHERE id=900000001").update();
			throw new CustomException(ErrorCode.GROUP_INTEGRATION_UNAVAILABLE);
		}).when(integrations).create(anyLong(), anyLong());
		request(900000001, key, payload()).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_INTEGRATION_UNAVAILABLE"));
		assertEquals(0, groupCount());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_members WHERE user_id=900000001").query(Integer.class).single());
		assertEquals("ACTIVE", jdbc.sql("SELECT status FROM users WHERE id=900000001").query(String.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM group_interests i LEFT JOIN groups g ON i.group_id=g.id WHERE g.id IS NULL")
				.query(Integer.class).single());
		doCallRealMethod().when(integrations).create(anyLong(), anyLong());
		request(900000001, key, payload()).andExpect(status().isCreated());
		assertEquals(1, groupCount());
	}
}
