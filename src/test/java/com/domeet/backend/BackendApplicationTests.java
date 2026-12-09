package com.domeet.backend;

import com.domeet.backend.domain.matching.service.CurrentGroupSelection;
import com.domeet.backend.domain.group.repository.UserGroupContextRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@SpringBootTest
class BackendApplicationTests {
	@Autowired
	CurrentGroupSelection currentGroupSelection;

	@MockitoBean
	UserGroupContextRepository contexts;

	@Test
	void contextLoads() {
	}

	@Test
	void defaultProfileUsesThePersistedCurrentGroup() {
		when(contexts.findGroupIdByUserId(1)).thenReturn(java.util.Optional.of(7L));

		assertInstanceOf(com.domeet.backend.domain.matching.service.PersistentCurrentGroupSelection.class,
				currentGroupSelection);
		assertEquals(java.util.OptionalLong.of(7), currentGroupSelection.findCurrentGroupId(1));
	}

}
