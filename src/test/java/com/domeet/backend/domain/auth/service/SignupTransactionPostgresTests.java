package com.domeet.backend.domain.auth.service;

import com.domeet.backend.domain.auth.repository.SignupProgressRepository;
import com.domeet.backend.domain.terms.dto.TermsRequest.Item;
import com.domeet.backend.domain.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
class SignupTransactionPostgresTests {

	@Autowired
	private SignupService signup;

	@Autowired
	private UserRepository users;

	@Autowired
	private JdbcClient jdbc;

	@MockitoSpyBean
	private SignupProgressRepository progress;

	@Test
	void rollsBackUserSocialLinkAndProgressWhenLastWriteFails() {
		long userCount = users.count();
		int progressCount = jdbc.sql("SELECT count(*) FROM signup_progress").query(Integer.class).single();
		String subject = UUID.randomUUID().toString();
		doThrow(new DataAccessResourceFailureException("Simulated final write failure"))
				.when(progress).createForIdentityVerification(anyLong(), any());

		assertThrows(DataAccessResourceFailureException.class, () -> signup.consentForGoogle(subject,
				List.of(new Item("service", "draft-1"), new Item("privacy", "draft-1"))));

		assertEquals(userCount, users.count());
		assertEquals(progressCount, jdbc.sql("SELECT count(*) FROM signup_progress").query(Integer.class).single());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM social_accounts WHERE provider_user_id = :subject")
				.param("subject", subject).query(Integer.class).single());
	}
}
