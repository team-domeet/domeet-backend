package com.domeet.backend;

import com.domeet.backend.domain.matching.service.CurrentGroupSelection;
import com.domeet.backend.domain.matching.service.UnavailableCurrentGroupSelection;
import com.domeet.backend.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
class BackendApplicationTests {
	@Autowired
	CurrentGroupSelection currentGroupSelection;

	@Test
	void contextLoads() {
	}

	@Test
	void defaultProfileFailsClosedUntilCurrentGroupSelectionIsConnected() {
		assertInstanceOf(UnavailableCurrentGroupSelection.class, currentGroupSelection);
		assertThrows(CustomException.class, () -> currentGroupSelection.findCurrentGroupId(1));
	}

}
