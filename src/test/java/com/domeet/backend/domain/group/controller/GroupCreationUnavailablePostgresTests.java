package com.domeet.backend.domain.group.controller;

import com.domeet.backend.domain.group.service.DevelopmentGroupIntegrations;
import com.domeet.backend.domain.group.service.UnavailableGroupIntegrations;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class GroupCreationUnavailablePostgresTests extends GroupTestSupport {

	@Autowired
	private ApplicationContext context;

	@Test
	void defaultProfileStillRequiresGroupCreationEligibility() throws Exception {
		assertTrue(context.getBeansOfType(DevelopmentGroupIntegrations.class).isEmpty());
		assertEquals(1, context.getBeansOfType(UnavailableGroupIntegrations.class).size());
		request(900000001, UUID.randomUUID().toString(), payload()).andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.code").value("GROUP_INTEGRATION_UNAVAILABLE"));
		assertEquals(0, groupCount());
	}
}
