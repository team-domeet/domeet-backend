package com.domeet.backend.domain.matching.controller;

import java.time.Instant;

import com.domeet.backend.domain.auth.service.LoginSessionService;
import com.domeet.backend.domain.group.service.GroupChatCreator;
import com.domeet.backend.domain.matching.service.MatchExpirationService;
import com.domeet.backend.domain.matching.service.MatchVoteReminderService;
import com.domeet.backend.domain.notification.client.FcmPushClient;
import com.domeet.backend.domain.notification.repository.PushDeliveryRepository;
import com.domeet.backend.domain.notification.service.PushDeliveryService;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"spring.datasource.hikari.maximum-pool-size=2", "domeet.matching.expiration.initial-delay-ms=3600000", "domeet.matching.expiration.fixed-delay-ms=3600000", "domeet.notification.fcm-enabled=true", "domeet.notification.fcm-initial-delay-ms=3600000", "domeet.group.mock.allowed-user-ids=920000001,920000002,920000003,920000004,920000005,920000006,920000007,920000008,920000009,920000010,920000011,920000012,920000013,920000014,920000015,920000016,920000017,920000018,920000019,920000020"})
@AutoConfigureMockMvc
@ActiveProfiles("group-mock")
class MatchRequestPostgresTests {
	private static final long FIRST_USER_ID = 920000001;
	private static final String REGION_CODE = "test-match-dong";

	@Autowired
	MockMvc mvc;
	@Autowired
	JdbcClient jdbc;
	@Autowired
	DataSource dataSource;
	@Autowired
	LoginSessionService sessions;
	@Autowired
	GroupChatCreator chats;
	@Autowired
	MatchExpirationService expirations;
	@Autowired
	MatchVoteReminderService reminders;
	@Autowired
	PushDeliveryService pushDelivery;
	@Autowired
	PushDeliveryRepository pushDeliveries;
	@Autowired
	PlatformTransactionManager transactionManager;
	@MockitoBean
	FcmPushClient fcm;

	private record ChatPair(long roomId, long receiverId) {}

	private ChatPair createChatPair(boolean official) throws Exception {
		long groupId = createGroup(FIRST_USER_ID);
		addMember(groupId, FIRST_USER_ID);
		addMember(groupId, FIRST_USER_ID + 1);
		long roomId;
		long receiverId;
		if (official) {
			long target = createGroup(FIRST_USER_ID + 3);
			addMember(target, FIRST_USER_ID + 3);
			addMember(target, FIRST_USER_ID + 4);
			long matchId = createMatchRequest(target, FIRST_USER_ID);
			castVote(matchId, FIRST_USER_ID, "APPROVE").andExpect(status().isCreated());
			castVote(matchId, FIRST_USER_ID + 3, "APPROVE").andExpect(status().isCreated());
			roomId = jdbc.sql("SELECT id FROM group_chat_rooms WHERE match_request_id=:id")
					.param("id", matchId).query(Long.class).single();
			receiverId = FIRST_USER_ID + 3;
		} else {
			chats.create(groupId, FIRST_USER_ID);
			roomId = jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id")
					.param("id", groupId).query(Long.class).single();
			receiverId = FIRST_USER_ID + 1;
			jdbc.sql("""
					INSERT INTO group_chat_members (chat_room_id,user_id,joined_at,created_at)
					VALUES (:room,:user,statement_timestamp(),statement_timestamp())
					""").param("room", roomId).param("user", receiverId).update();
		}
		return new ChatPair(roomId, receiverId);
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void masksLatestPreviewOnlyForTheBlockerUntilUnblocked(boolean official) throws Exception {
		var pair = createChatPair(official);
		String viewer = authorization(pair.receiverId());
		String sender = authorization(FIRST_USER_ID);
		sendSettingsMessage(pair.roomId(), sender);
		String path = "/api/v1/chat-rooms";
		var before = mvc.perform(get(path).header("Authorization", viewer))
				.andExpect(status().isOk()).andExpect(jsonPath("$[0].roomId").value(pair.roomId()))
				.andExpect(jsonPath("$[0].lastMessagePreview").value("fixture")).andReturn();
		var time = tools.jackson.databind.json.JsonMapper.shared()
				.readTree(before.getResponse().getContentAsByteArray()).get(0).path("lastMessageAt").asString();

		jdbc.sql("INSERT INTO user_blocks (blocker_user_id,blocked_user_id) VALUES (:viewer,:sender)")
				.param("viewer", pair.receiverId()).param("sender", FIRST_USER_ID).update();
		mvc.perform(get(path).header("Authorization", viewer))
				.andExpect(status().isOk()).andExpect(jsonPath("$[0].roomId").value(pair.roomId()))
				.andExpect(jsonPath("$[0].lastMessagePreview").value("차단한 사용자의 메시지예요."))
				.andExpect(jsonPath("$[0].lastMessageAt").value(time))
				.andExpect(jsonPath("$[0].unreadCount").value(1));
		mvc.perform(get(path).header("Authorization", sender))
				.andExpect(status().isOk()).andExpect(jsonPath("$[0].lastMessagePreview").value("fixture"));
		jdbc.sql("DELETE FROM user_blocks WHERE blocker_user_id=:viewer AND blocked_user_id=:sender")
				.param("viewer", pair.receiverId()).param("sender", FIRST_USER_ID).update();
		mvc.perform(get(path).header("Authorization", viewer))
				.andExpect(status().isOk()).andExpect(jsonPath("$[0].lastMessagePreview").value("fixture"));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void pushSettingsSkipQueuedAndNewPushesWhileKeepingInboxAndUnreadCounts(boolean official) throws Exception {
		var fixture = createChatPair(official);
		long roomId = fixture.roomId();
		long receiverId = fixture.receiverId();
		registerMatchPushDevice(receiverId, "settings-device");
		String receiver = authorization(receiverId);
		String otherDevice = authorization(receiverId);
		String sender = authorization(FIRST_USER_ID);
		String globalPath = "/api/v1/notifications/push-settings";
		String roomPath = "/api/v1/chat-rooms/{roomId}/push-settings";
		mvc.perform(get(globalPath).header("Authorization", receiver)).andExpect(status().isOk())
				.andExpect(jsonPath("$.pushEnabled").value(true));
		mvc.perform(get(roomPath, roomId).header("Authorization", receiver)).andExpect(status().isOk())
				.andExpect(jsonPath("$.pushMuted").value(false));
		mvc.perform(put(roomPath, roomId).header("Authorization", authorization(FIRST_USER_ID + 2))
				.contentType("application/json").content("{\"pushMuted\":true}")).andExpect(status().isNotFound());
		mvc.perform(put(globalPath).header("Authorization", receiver).contentType("application/json").content("{}"))
				.andExpect(status().isBadRequest());

		sendSettingsMessage(roomId, sender);
		mvc.perform(put(globalPath).header("Authorization", receiver).contentType("application/json").content("{\"pushEnabled\":false}"))
				.andExpect(status().isNoContent());
		mvc.perform(get(globalPath).header("Authorization", otherDevice)).andExpect(status().isOk())
				.andExpect(jsonPath("$.pushEnabled").value(false));
		pushDelivery.deliverPending();
		sendSettingsMessage(roomId, sender);
		assertEquals(0, jdbc.sql("SELECT count(*) FROM notification_push_deliveries").query(Integer.class).single());
		mvc.perform(put(globalPath).header("Authorization", receiver).contentType("application/json").content("{\"pushEnabled\":true}"))
				.andExpect(status().isNoContent());
		sendSettingsMessage(roomId, sender);
		mvc.perform(put(roomPath, roomId).header("Authorization", receiver).contentType("application/json").content("{\"pushMuted\":true}"))
				.andExpect(status().isNoContent());
		mvc.perform(get(roomPath, roomId).header("Authorization", otherDevice)).andExpect(status().isOk())
				.andExpect(jsonPath("$.pushMuted").value(true));
		pushDelivery.deliverPending();
		sendSettingsMessage(roomId, sender);
		assertEquals(0, jdbc.sql("SELECT count(*) FROM notification_push_deliveries").query(Integer.class).single());
		verify(fcm, times(0)).send(eq("settings-device"), anyLong(), anyString(), anyString(), anyLong());
		mvc.perform(put(roomPath, roomId).header("Authorization", receiver).contentType("application/json").content("{\"pushMuted\":false}"))
				.andExpect(status().isNoContent());
		sendSettingsMessage(roomId, sender);
		pushDelivery.deliverPending();
		verify(fcm).send(eq("settings-device"), anyLong(), anyString(), anyString(), anyLong());
		mvc.perform(get("/api/v1/notifications").header("Authorization", receiver)).andExpect(status().isOk())
				.andExpect(jsonPath("$.notifications.length()").value(official ? 7 : 5));
		mvc.perform(get("/api/v1/chat-rooms").header("Authorization", receiver)).andExpect(status().isOk())
				.andExpect(jsonPath("$[0].unreadCount").value(5));
	}

	private void sendSettingsMessage(long roomId, String sender) throws Exception {
		mvc.perform(post("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", sender)
				.contentType("application/json").content("{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"content\":\"fixture\"}"))
				.andExpect(status().isCreated());
	}

	@Test
	void temporaryRestrictionInvalidatesVotesAndOnlyFutureVotesAreAvailableAfterRelease() throws Exception {
		long restrictedUser = FIRST_USER_ID + 1;
		long operator = FIRST_USER_ID + 19;
		long requester = createGroup(FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID);
		addMember(requester, restrictedUser);
		addMember(requester, FIRST_USER_ID + 2);
		long firstTarget = createGroup(FIRST_USER_ID + 3);
		addMember(firstTarget, FIRST_USER_ID + 3);
		addMember(firstTarget, FIRST_USER_ID + 4);
		long secondTarget = createGroup(FIRST_USER_ID + 5);
		addMember(secondTarget, FIRST_USER_ID + 5);
		addMember(secondTarget, FIRST_USER_ID + 6);
		long thirdTarget = createGroup(FIRST_USER_ID + 7);
		addMember(thirdTarget, FIRST_USER_ID + 7);
		addMember(thirdTarget, FIRST_USER_ID + 8);
		long existing = createMatchRequest(firstTarget, FIRST_USER_ID);
		castVote(existing, restrictedUser, "REJECT").andExpect(status().isCreated());
		castVote(existing, FIRST_USER_ID, "APPROVE").andExpect(status().isCreated());
		jdbc.sql("INSERT INTO admin_accounts (user_id, role, is_active) VALUES (:user, 'ADMIN', true)")
				.param("user", operator).update();
		String adminAuth = authorization(operator);
		var started = mvc.perform(post("/api/v1/admin/users/{userId}/temporary-restrictions", restrictedUser)
				.header("Authorization", adminAuth).contentType("application/json")
				.content("{\"days\":1,\"reason\":\"investigation\"}")).andExpect(status().isCreated()).andReturn();
		long restrictionId = tools.jackson.databind.json.JsonMapper.shared()
				.readTree(started.getResponse().getContentAsString()).path("id").asLong();

		mvc.perform(get(voteStatusPath(existing)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.groups[0].eligibleVoterCount").value(2))
				.andExpect(jsonPath("$.groups[0].approveCount").value(1))
				.andExpect(jsonPath("$.groups[0].rejectCount").value(0));
		assertEquals("REJECT", jdbc.sql("""
				SELECT choice FROM match_votes WHERE match_vote_group_id = :groupId AND user_id = :userId
				""").param("groupId", voteGroupId(existing, requester)).param("userId", restrictedUser)
				.query(String.class).single());
		long during = createMatchRequest(secondTarget, FIRST_USER_ID);
		assertEquals("USER_RESTRICTED", jdbc.sql("""
				SELECT invalid_reason FROM match_vote_eligibilities
				WHERE match_vote_group_id = :groupId AND user_id = :userId
				""").param("groupId", voteGroupId(during, requester)).param("userId", restrictedUser)
				.query(String.class).single());
		mvc.perform(post("/api/v1/admin/users/{userId}/temporary-restrictions/{id}/releases",
						restrictedUser, restrictionId).header("Authorization", adminAuth).contentType("application/json")
				.content("{\"reason\":\"investigation finished\"}")).andExpect(status().isNoContent());
		castVote(existing, restrictedUser, "APPROVE").andExpect(status().isForbidden());
		castVote(during, restrictedUser, "APPROVE").andExpect(status().isForbidden());
		castVote(existing, FIRST_USER_ID + 3, "APPROVE").andExpect(status().isCreated());
		assertEquals("MATCHED", jdbc.sql("SELECT status FROM match_requests WHERE id = :id")
				.param("id", existing).query(String.class).single());
		long after = createMatchRequest(thirdTarget, FIRST_USER_ID);
		castVote(after, restrictedUser, "APPROVE").andExpect(status().isCreated());
	}

	@ParameterizedTest
	@ValueSource(booleans = {true, false})
	void deliversChatPushOnlyWhileRecipientCanAccessMessageAndIsNotViewing(boolean official) throws Exception {
		long requester = createGroup(FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID + 1);
		long target = createGroup(FIRST_USER_ID + 2);
		addMember(target, FIRST_USER_ID + 2);
		addMember(target, FIRST_USER_ID + 3);
		long roomId;
		long recipientId;
		if (official) {
			long matchId = createMatchRequest(target, FIRST_USER_ID);
			castVote(matchId, FIRST_USER_ID, "APPROVE").andExpect(status().isCreated());
			castVote(matchId, FIRST_USER_ID + 2, "APPROVE").andExpect(status().isCreated());
			roomId = jdbc.sql("SELECT id FROM group_chat_rooms WHERE match_request_id=:id")
					.param("id", matchId).query(Long.class).single();
			recipientId = FIRST_USER_ID + 2;
		} else {
			chats.create(requester, FIRST_USER_ID);
			roomId = jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id")
					.param("id", requester).query(Long.class).single();
			recipientId = FIRST_USER_ID + 1;
			jdbc.sql("""
					INSERT INTO group_chat_members (chat_room_id,user_id,joined_at,created_at)
					VALUES (:room,:user,statement_timestamp(),statement_timestamp())
					""").param("room", roomId).param("user", recipientId).update();
		}
		registerMatchPushDevice(recipientId, "chat-device");
		String viewer = authorization(recipientId);
		String sender = authorization(FIRST_USER_ID);
		String path = "/api/v1/chat-rooms/{roomId}/messages";
		for (int round = 0; round < 3; round++) {
			var sent = mvc.perform(post(path, roomId).header("Authorization", sender)
					.contentType("application/json").content("{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"content\":\"fixture\"}"))
					.andExpect(status().isCreated()).andReturn();
			long messageId = tools.jackson.databind.json.JsonMapper.shared().readTree(sent.getResponse().getContentAsString()).path("id").asLong();
			if (round == 0) {
				pushDelivery.deliverPending();
			} else if (round == 1) {
				UUID view = UUID.randomUUID();
				mvc.perform(put("/api/v1/chat-rooms/{roomId}/views/{viewId}", roomId, view).header("Authorization", viewer))
						.andExpect(status().isNoContent());
				pushDelivery.deliverPending();
				mvc.perform(delete("/api/v1/chat-rooms/views/{viewId}", view).header("Authorization", viewer))
						.andExpect(status().isNoContent());
			} else {
				mvc.perform(delete(path + "/{messageId}", roomId, messageId).header("Authorization", sender))
						.andExpect(status().isNoContent());
				pushDelivery.deliverPending();
			}
		}
		verify(fcm, times(1)).send(eq("chat-device"), anyLong(), anyString(), anyString(), anyLong());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM notification_push_deliveries").query(Integer.class).single());
	}

	@Test
	void deliversMatchPushAndSkipsReminderAfterVoting() throws Exception {
		long requester = createGroup(FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID + 1);
		long target = createGroup(FIRST_USER_ID + 2);
		addMember(target, FIRST_USER_ID + 2);
		addMember(target, FIRST_USER_ID + 3);
		mvc.perform(put("/api/v1/notifications/push-token").header("Authorization", authorization(FIRST_USER_ID))
				.contentType("application/json").content("{\"token\":\"match-device\",\"platform\":\"ANDROID\"}"))
				.andExpect(status().isNoContent());
		when(fcm.send(eq("match-device"), anyLong(), anyString(), anyString(), anyLong()))
				.thenReturn(new FcmPushClient.Result(FcmPushClient.Outcome.SENT, Duration.ZERO));
		long id = createMatchRequest(target, FIRST_USER_ID);
		pushDelivery.deliverPending();
		verify(fcm).send(eq("match-device"), anyLong(), anyString(), anyString(), anyLong());
		jdbc.sql("UPDATE match_requests SET expires_at=statement_timestamp()+interval '3 hours' WHERE id=:id")
				.param("id", id).update();
		assertEquals(1, reminders.remindDueVotes());
		castVote(id, FIRST_USER_ID, "APPROVE").andExpect(status().isCreated());
		pushDelivery.deliverPending();
		verify(fcm).send(eq("match-device"), anyLong(), anyString(), anyString(), anyLong());
		castVote(id, FIRST_USER_ID + 2, "APPROVE").andExpect(status().isCreated());
		pushDelivery.deliverPending();
		verify(fcm, times(2)).send(eq("match-device"), anyLong(), anyString(), anyString(), anyLong());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM notification_push_deliveries").query(Integer.class).single());
	}

	@Test
	void remindsOnlyPendingVotersInTheFinalThreeHoursOnce() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long id = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(id, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		assertEquals(0, reminders.remindDueVotes());
		jdbc.sql("UPDATE match_requests SET expires_at=statement_timestamp()+interval '3 hours' WHERE id=:id")
				.param("id", id).update();

		assertEquals(1, reminders.remindDueVotes());
		assertEquals(0, reminders.remindDueVotes());
		assertEquals(List.of(FIRST_USER_ID, FIRST_USER_ID + 2, FIRST_USER_ID + 3), jdbc.sql("""
				SELECT n.user_id FROM notifications n JOIN notification_events e ON e.id=n.event_id
				WHERE e.event_key='MATCH_VOTING_REMINDER:' || :id ORDER BY n.user_id
				""").param("id", id).query(Long.class).list());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.notifications[0].type").value("MATCH_VOTING_REMINDER"))
				.andExpect(jsonPath("$.notifications[0].matchRequestId").value(id));
	}

	@DynamicPropertySource
	static void signingKey(DynamicPropertyRegistry registry) {
		registry.add("DOMEET_ACCESS_TOKEN_SECRET", () -> Base64.getEncoder().encodeToString(new byte[32]));
	}

	@BeforeEach
	void fixtures() {
		clearFixtures();
		for (int offset = 0; offset < 20; offset++) {
			jdbc.sql("INSERT INTO users (id,status) OVERRIDING SYSTEM VALUE VALUES (:id,'ACTIVE')")
					.param("id", FIRST_USER_ID + offset).update();
		}
		jdbc.sql("INSERT INTO regions (code,name,level,is_active) VALUES (:code,'매칭 테스트동','EUPMYEONDONG',true) ON CONFLICT (code) DO UPDATE SET is_active=true")
				.param("code", REGION_CODE).update();
	}

	@AfterEach
	void cleanup() {
		clearFixtures();
	}

	@Test
	void createsMatchStateTablesWithConcurrencyIndexes() {
		assertTrue(tableExists("match_requests"));
		assertTrue(tableExists("match_vote_groups"));
		assertTrue(tableExists("match_vote_eligibilities"));
		assertTrue(tableExists("match_votes"));
		assertTrue(indexExists("uq_match_requests_active_group_pair"));
		assertTrue(indexExists("idx_match_requests_active_requester_group"));
		assertTrue(indexExists("idx_match_requests_active_target_group"));
		assertTrue(indexExists("uq_match_votes_vote_group_user"));
		assertTrue(indexExists("idx_match_votes_user_id_vote_group_id"));
	}

	@Test
	void returnsOnlyGroupVoteAggregatesToAnActiveMemberOfEitherGroup() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);

		mvc.perform(post(votePath(requestId)).header("Authorization", authorization(FIRST_USER_ID + 1))
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());
		mvc.perform(post(votePath(requestId)).header("Authorization", authorization(FIRST_USER_ID + 2))
				.contentType("application/json").content("{\"choice\":\"REJECT\"}"))
				.andExpect(status().isCreated());
		mvc.perform(post(votePath(requestId)).header("Authorization", authorization(FIRST_USER_ID + 3))
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());
		mvc.perform(post(votePath(requestId)).header("Authorization", authorization(FIRST_USER_ID + 4))
				.contentType("application/json").content("{\"choice\":\"REJECT\"}"))
				.andExpect(status().isCreated());
		long requesterVoteGroup = voteGroupId(requestId, requesterGroup);
		jdbc.sql("UPDATE match_vote_eligibilities SET is_eligible=false, invalid_reason='GROUP_LEFT', invalidated_at=statement_timestamp() WHERE match_vote_group_id=:group AND user_id=:user")
				.param("group", requesterVoteGroup).param("user", FIRST_USER_ID + 2).update();

		MvcResult result = mvc.perform(get(voteStatusPath(requestId))
				.header("Authorization", authorization(FIRST_USER_ID + 3)))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.matchRequestId").value(requestId))
				.andExpect(jsonPath("$.status").value("VOTING"))
				.andExpect(jsonPath("$.myChoice").value("APPROVE"))
				.andExpect(jsonPath("$.canVote").value(true))
				.andExpect(jsonPath("$.groups.length()").value(2))
				.andExpect(jsonPath("$.groups[0].groupId").value(requesterGroup))
				.andExpect(jsonPath("$.groups[0].eligibleVoterCount").value(2))
				.andExpect(jsonPath("$.groups[0].approveCount").value(1))
				.andExpect(jsonPath("$.groups[0].rejectCount").value(0))
				.andExpect(jsonPath("$.groups[0].pendingCount").value(1))
				.andExpect(jsonPath("$.groups[1].groupId").value(targetGroup))
				.andExpect(jsonPath("$.groups[1].eligibleVoterCount").value(2))
				.andExpect(jsonPath("$.groups[1].approveCount").value(1))
				.andExpect(jsonPath("$.groups[1].rejectCount").value(1))
				.andExpect(jsonPath("$.groups[1].pendingCount").value(0))
				.andReturn();

		String response = result.getResponse().getContentAsString();
		assertFalse(response.contains("userId"));
		assertFalse(response.contains("voter"));
		assertFalse(response.contains("\"REJECT\""));
	}

	@Test
	void listsAccessibleActiveVotesWithUnvotedFirstAndEarliestDeadlineNext() throws Exception {
		long requester = createGroup(FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID + 1);
		var requestIds = new java.util.ArrayList<Long>();
		for (int index = 0; index < 4; index++) {
			long leader = FIRST_USER_ID + 2L + index * 2;
			long target = createGroup(leader);
			addMember(target, leader);
			addMember(target, leader + 1);
			requestIds.add(createMatchRequest(target, FIRST_USER_ID));
		}
		long voted = requestIds.get(0);
		long later = requestIds.get(1);
		long earlier = requestIds.get(2);
		long expired = requestIds.get(3);
		jdbc.sql("""
				UPDATE match_requests SET expires_at = CASE id
				  WHEN :voted THEN statement_timestamp()+interval '1 hour'
				  WHEN :earlier THEN statement_timestamp()+interval '2 hours'
				  WHEN :later THEN statement_timestamp()+interval '3 hours' END
				WHERE id IN (:voted,:earlier,:later)
				""").param("voted", voted).param("earlier", earlier).param("later", later).update();
		jdbc.sql("UPDATE match_requests SET started_at=now()-interval '25 hours', expires_at=now()-interval '1 second' WHERE id=:id")
				.param("id", expired).update();
		String authorization = authorization(FIRST_USER_ID);
		mvc.perform(post(votePath(voted)).header("Authorization", authorization)
				.contentType("application/json").content("{\"choice\":\"REJECT\"}"))
				.andExpect(status().isCreated());

		String path = "/api/v1/users/me/active-match-votes";
		mvc.perform(get(path)).andExpect(status().isUnauthorized());
		mvc.perform(get(path).header("Authorization", authorization(FIRST_USER_ID + 12)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.votes").isEmpty());
		mvc.perform(get(path).header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.votes.length()").value(3))
				.andExpect(jsonPath("$.votes[0].matchRequestId").value(earlier))
				.andExpect(jsonPath("$.votes[1].matchRequestId").value(later))
				.andExpect(jsonPath("$.votes[2].matchRequestId").value(voted))
				.andExpect(jsonPath("$.votes[2].hasVoted").value(true))
				.andExpect(jsonPath("$.votes[0].hasVoted").value(false))
				.andExpect(jsonPath("$.votes[0].requesterGroupName").isString())
				.andExpect(jsonPath("$.votes[0].targetGroupName").isString())
				.andExpect(jsonPath("$.votes[0].myChoice").doesNotExist());
		jdbc.sql("UPDATE group_members SET left_at=now(), leave_reason='LEFT' WHERE group_id=:group AND user_id=:user AND left_at IS NULL")
				.param("group", requester).param("user", FIRST_USER_ID + 1).update();
		mvc.perform(get(path).header("Authorization", authorization(FIRST_USER_ID + 1)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.votes").isEmpty());
	}

	@Test
	void listsOnlyMyCompletedVotesInStableTwentyItemCursorPages() throws Exception {
		var requestIds = new java.util.ArrayList<Long>();
		for (int index = 0; index < 21; index++) {
			requestIds.add(seedVoteHistory(FIRST_USER_ID, index % 2 == 0 ? "MATCHED" : "FAILED", "APPROVE"));
		}
		seedVoteHistory(FIRST_USER_ID + 1, "MATCHED", "REJECT");
		seedVoteHistory(FIRST_USER_ID, "VOTING", "REJECT");

		MvcResult first = mvc.perform(get("/api/v1/users/me/match-votes")
				.header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.votes.length()").value(20))
				.andExpect(jsonPath("$.votes[0].matchRequestId").value(requestIds.get(20)))
				.andExpect(jsonPath("$.votes[0].myChoice").value("APPROVE"))
				.andExpect(jsonPath("$.votes[0].status").value("MATCHED"))
				.andExpect(jsonPath("$.votes[0].failureReason").doesNotExist())
				.andExpect(jsonPath("$.nextCursor").isNotEmpty())
				.andReturn();
		var firstBody = tools.jackson.databind.json.JsonMapper.shared().readTree(first.getResponse().getContentAsString());
		String cursor = firstBody.path("nextCursor").asText();
		assertFalse(first.getResponse().getContentAsString().contains("userId"));

		var second = mvc.perform(get("/api/v1/users/me/match-votes").param("cursor", cursor)
				.header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.votes.length()").value(1))
				.andExpect(jsonPath("$.votes[0].matchRequestId").value(requestIds.getFirst()))
				.andExpect(jsonPath("$.nextCursor").isEmpty()).andReturn();
		assertFalse(second.getResponse().getContentAsString().contains("REJECT"));
	}

	@Test
	void returnsEmptyPastVotePageAndRejectsInvalidCursorOrMissingSession() throws Exception {
		mvc.perform(get("/api/v1/users/me/match-votes").header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.votes").isEmpty())
				.andExpect(jsonPath("$.nextCursor").isEmpty());
		mvc.perform(get("/api/v1/users/me/match-votes").param("cursor", "not-a-cursor")
				.header("Authorization", authorization(FIRST_USER_ID))).andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/users/me/match-votes")).andExpect(status().isUnauthorized());
	}

	@Test
	void doesNotReturnMyChoiceAfterMyEligibilityIsInvalidated() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		mvc.perform(post(votePath(requestId)).header("Authorization", authorization(FIRST_USER_ID + 2))
				.contentType("application/json").content("{\"choice\":\"REJECT\"}"))
				.andExpect(status().isCreated());
		jdbc.sql("UPDATE match_vote_eligibilities SET is_eligible=false, invalid_reason='GROUP_LEFT', invalidated_at=statement_timestamp() WHERE match_vote_group_id=:group AND user_id=:user")
				.param("group", voteGroupId(requestId, requesterGroup)).param("user", FIRST_USER_ID + 2).update();

		MvcResult result = mvc.perform(get(voteStatusPath(requestId))
				.header("Authorization", authorization(FIRST_USER_ID + 2)))
				.andExpect(status().isOk()).andReturn();
		var json = tools.jackson.databind.json.JsonMapper.shared().readTree(result.getResponse().getContentAsString());
		assertTrue(json.get("myChoice").isNull());
		assertFalse(json.get("canVote").asBoolean());
	}

	@Test
	void rejectsVoteStatusForNonParticipantAndMissingRequest() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);

		mvc.perform(get(voteStatusPath(requestId))).andExpect(status().isUnauthorized())
				.andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(get(voteStatusPath(requestId)).header("Authorization", authorization(FIRST_USER_ID + 5)))
				.andExpect(status().isForbidden()).andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(get(voteStatusPath(requestId + 1000)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isNotFound()).andExpect(header().string("Cache-Control", "no-store"));
		mvc.perform(get(voteStatusPath(0)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control", "no-store"));
	}

	@Test
	void returnsGroupVoteStatusAfterRequestHasEnded() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		jdbc.sql("UPDATE match_requests SET status='FAILED', failure_reason='EXPIRED', vote_ended_at=statement_timestamp(), ended_at=statement_timestamp() WHERE id=:id")
				.param("id", requestId).update();
		jdbc.sql("UPDATE match_requests SET expires_at=statement_timestamp()+interval '1 hour' WHERE id=:id")
				.param("id", requestId).update();
		jdbc.sql("UPDATE match_vote_groups SET status='FAILED' WHERE match_request_id=:id")
				.param("id", requestId).update();

		mvc.perform(get(voteStatusPath(requestId)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("FAILED"))
				.andExpect(jsonPath("$.canVote").value(false))
				.andExpect(jsonPath("$.remainingSeconds").value(0))
				.andExpect(jsonPath("$.groups[0].eligibleVoterCount").value(2))
				.andExpect(jsonPath("$.groups[0].pendingCount").value(2));
	}

	@Test
	void expiresOnlyRequestsAtOrPastDeadlineAndFailsBothVoteGroupsOnce() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long dueTarget = createGroup(FIRST_USER_ID + 2);
		addMember(dueTarget, FIRST_USER_ID + 2);
		addMember(dueTarget, FIRST_USER_ID + 3);
		registerMatchPushDevice(FIRST_USER_ID + 2, "expired-device");
		long dueRequest = createMatchRequest(dueTarget, FIRST_USER_ID);
		castVote(dueRequest, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		jdbc.sql("UPDATE match_requests SET expires_at=statement_timestamp() WHERE id=:id")
				.param("id", dueRequest).update();

		long futureTarget = createGroup(FIRST_USER_ID + 4);
		addMember(futureTarget, FIRST_USER_ID + 4);
		addMember(futureTarget, FIRST_USER_ID + 5);
		long futureRequest = createMatchRequest(futureTarget, FIRST_USER_ID);

		assertEquals(1, expirations.expireDueRequests());
		assertEquals("FAILED", matchRequestStatus(dueRequest));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_requests WHERE id=:id AND failure_reason='EXPIRED' AND vote_ended_at=ended_at")
				.param("id", dueRequest).query(Integer.class).single());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id=:id AND status='FAILED'")
				.param("id", dueRequest).query(Integer.class).single());
		assertEquals("VOTING", matchRequestStatus(futureRequest));
		assertEquals(0, expirations.expireDueRequests());
		pushDelivery.deliverPending();
		verify(fcm).send(eq("expired-device"), anyLong(),
				eq(com.domeet.backend.domain.notification.entity.NotificationType.MATCH_EXPIRED.title()), anyString(), anyLong());
		verify(fcm, times(1)).send(eq("expired-device"), anyLong(), anyString(), anyString(), anyLong());
		assertEquals(4, jdbc.sql("""
				SELECT count(*) FROM notifications n JOIN notification_events e ON e.id=n.event_id
				WHERE e.event_key='MATCH_EXPIRED:' || :id AND n.target_id IS NULL
				""").param("id", dueRequest).query(Integer.class).single());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(3))
				.andExpect(jsonPath("$.notifications[0].type").value("MATCH_EXPIRED"))
				.andExpect(jsonPath("$.notifications[0].chatRoomId").doesNotExist());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID + 4)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(1))
				.andExpect(jsonPath("$.notifications[0].matchRequestId").value(futureRequest));
		mvc.perform(get(voteStatusPath(dueRequest)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("FAILED"))
				.andExpect(jsonPath("$.remainingSeconds").value(0));
	}

	@Test
	void processesExpiredRequestsInBoundedBatches() {
		for (int index = 0; index < 101; index++) {
			long requester = createGroup(FIRST_USER_ID);
			long target = createGroup(FIRST_USER_ID + 1);
			long requestId = jdbc.sql("INSERT INTO match_requests (requester_group_id,target_group_id,requested_by,status,started_at,expires_at) VALUES (:requester,:target,:user,'VOTING',statement_timestamp()-interval '1 day',statement_timestamp()-interval '1 second') RETURNING id")
					.param("requester", requester).param("target", target).param("user", FIRST_USER_ID).query(Long.class).single();
			jdbc.sql("INSERT INTO match_vote_groups (match_request_id,group_id,status) VALUES (:request,:requester,'VOTING'),(:request,:target,'VOTING')")
					.param("request", requestId).param("requester", requester).param("target", target).update();
		}

		assertEquals(100, expirations.expireDueRequests());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) AND status='VOTING'")
				.param("region", REGION_CODE).query(Integer.class).single());
		assertEquals(1, expirations.expireDueRequests());
		assertEquals(0, expirations.expireDueRequests());
	}

	@Test
	void concurrentExpirationWorkersSplitLockedRowsWithoutDuplicateTransitions() throws Exception {
		for (int index = 0; index < 4; index++) {
			long requester = createGroup(FIRST_USER_ID);
			long target = createGroup(FIRST_USER_ID + 1);
			long requestId = jdbc.sql("INSERT INTO match_requests (requester_group_id,target_group_id,requested_by,status,started_at,expires_at) VALUES (:requester,:target,:user,'VOTING',statement_timestamp()-interval '1 day',statement_timestamp()-interval '1 second') RETURNING id")
					.param("requester", requester).param("target", target).param("user", FIRST_USER_ID).query(Long.class).single();
			jdbc.sql("INSERT INTO match_vote_groups (match_request_id,group_id,status) VALUES (:request,:requester,'VOTING'),(:request,:target,'VOTING')")
					.param("request", requestId).param("requester", requester).param("target", target).update();
		}
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> expireWhenReleased(start));
			var second = executor.submit(() -> expireWhenReleased(start));
			start.countDown();
			assertEquals(4, first.get() + second.get());
		}
		assertEquals(4, jdbc.sql("SELECT count(*) FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) AND status='FAILED' AND failure_reason='EXPIRED'")
				.param("region", REGION_CODE).query(Integer.class).single());
		assertEquals(8, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region)) AND status='FAILED'")
				.param("region", REGION_CODE).query(Integer.class).single());
		assertEquals(4, jdbc.sql("""
				SELECT count(*) FROM notification_events e JOIN match_requests r ON r.id=e.reference_id
				JOIN groups g ON g.id=r.requester_group_id
				WHERE g.region_code=:region AND e.reference_type='MATCH_REQUEST' AND e.type='MATCH_EXPIRED'
				""").param("region", REGION_CODE).query(Integer.class).single());
	}

	@Test
	void countsDownFromDatabaseExpiryAndClampsExpiredVotingRequestWithoutTransition() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		jdbc.sql("UPDATE match_requests SET expires_at=statement_timestamp()+interval '30 seconds' WHERE id=:id")
				.param("id", requestId).update();

		MvcResult futureExpiry = mvc.perform(get(voteStatusPath(requestId)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VOTING"))
				.andExpect(jsonPath("$.canVote").value(true)).andReturn();
		long remainingSeconds = tools.jackson.databind.json.JsonMapper.shared()
				.readTree(futureExpiry.getResponse().getContentAsString()).path("remainingSeconds").asLong();
		assertTrue(remainingSeconds > 0 && remainingSeconds <= 30);

		jdbc.sql("UPDATE match_requests SET started_at=statement_timestamp()-interval '25 hours', expires_at=statement_timestamp()-interval '1 second' WHERE id=:id")
				.param("id", requestId).update();
		mvc.perform(get(voteStatusPath(requestId)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VOTING"))
				.andExpect(jsonPath("$.canVote").value(false))
				.andExpect(jsonPath("$.remainingSeconds").value(0));
		assertEquals("VOTING", jdbc.sql("SELECT status FROM match_requests WHERE id=:id")
				.param("id", requestId).query(String.class).single());
	}

	@Test
	void matchSucceedsOnlyAfterBothGroupsMeetTheirApprovalThreshold() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);

		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 2, "APPROVE").andExpect(status().isCreated());
		assertEquals("VOTING", matchRequestStatus(requestId));
		castVote(requestId, FIRST_USER_ID + 1, "REJECT").andExpect(status().isCreated());
		assertEquals("VOTING", matchRequestStatus(requestId));
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		assertEquals("VOTING", matchRequestStatus(requestId));

		castVote(requestId, FIRST_USER_ID + 3, "APPROVE").andExpect(status().isCreated());

		assertEquals("MATCHED", matchRequestStatus(requestId));
		mvc.perform(get(voteStatusPath(requestId)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("MATCHED"));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_requests WHERE id=:id AND vote_ended_at IS NOT NULL AND ended_at IS NULL")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id=:id AND status='PASSED' AND passed_at IS NOT NULL")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_rooms WHERE match_request_id=:id")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(5, jdbc.sql("SELECT count(*) FROM group_chat_members member JOIN group_chat_rooms room ON room.id=member.chat_room_id WHERE room.match_request_id=:id AND member.left_at IS NULL")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_success_events WHERE match_request_id=:id")
				.param("id", requestId).query(Integer.class).single());
		MvcResult rooms = mvc.perform(get("/api/v1/chat-rooms").header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$[0].roomType").value("OFFICIAL"))
				.andExpect(jsonPath("$[0].groupId").doesNotExist()).andExpect(jsonPath("$[0].matchRequestId").value(requestId))
				.andReturn();
		long roomId = tools.jackson.databind.json.JsonMapper.shared().readTree(rooms.getResponse().getContentAsString())
				.path(0).path("roomId").asLong();
		assertEquals(5, jdbc.sql("""
				SELECT count(*) FROM notifications n JOIN notification_events e ON e.id = n.event_id
				WHERE e.reference_id=:id AND e.type='MATCH_SUCCEEDED'
				""").param("id", requestId).query(Integer.class).single());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(2))
				.andExpect(jsonPath("$.notifications[0].type").value("MATCH_SUCCEEDED"))
				.andExpect(jsonPath("$.notifications[0].chatRoomId").value(roomId))
				.andExpect(jsonPath("$.notifications[1].type").value("MATCH_VOTING_STARTED"))
				.andExpect(jsonPath("$.notifications[1].matchRequestId").doesNotExist());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID + 5)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications").isEmpty());
		mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
		long notificationId = jdbc.sql("SELECT id FROM notifications WHERE user_id=:user AND type='MATCH_SUCCEEDED'")
				.param("user", FIRST_USER_ID).query(Long.class).single();
		String markReadPath = "/api/v1/notifications/{notificationId}/read";
		String ownerAuthorization = authorization(FIRST_USER_ID);
		mvc.perform(put(markReadPath, notificationId)).andExpect(status().isUnauthorized());
		mvc.perform(put(markReadPath, notificationId).header("Authorization", authorization(FIRST_USER_ID + 5)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
		mvc.perform(put(markReadPath, Long.MAX_VALUE).header("Authorization", ownerAuthorization))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
		var readStart = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			java.util.concurrent.Callable<Integer> read = () -> {
				readStart.await();
				return mvc.perform(put(markReadPath, notificationId).header("Authorization", ownerAuthorization))
						.andReturn().getResponse().getStatus();
			};
			var firstRead = executor.submit(read);
			var secondRead = executor.submit(read);
			readStart.countDown();
			assertEquals(204, firstRead.get(10, TimeUnit.SECONDS));
			assertEquals(204, secondRead.get(10, TimeUnit.SECONDS));
		}
		var readAt = jdbc.sql("SELECT read_at FROM notifications WHERE id=:id")
				.param("id", notificationId).query(Instant.class).single();
		mvc.perform(put(markReadPath, notificationId).header("Authorization", ownerAuthorization))
				.andExpect(status().isNoContent());
		assertEquals(readAt, jdbc.sql("SELECT read_at FROM notifications WHERE id=:id")
				.param("id", notificationId).query(Instant.class).single());
		mvc.perform(get("/api/v1/notifications").header("Authorization", ownerAuthorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].readAt").value(readAt.toString()));
		jdbc.sql("UPDATE notifications SET expires_at=created_at + interval '1 microsecond' WHERE user_id=:user")
				.param("user", FIRST_USER_ID).update();
		mvc.perform(put(markReadPath, notificationId).header("Authorization", ownerAuthorization))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications").isEmpty());
		jdbc.sql("""
				WITH new_events AS (
					INSERT INTO notification_events (event_key, type, reference_type, reference_id, created_at)
					SELECT 'fixture:' || :matchId || ':' || n, 'MATCH_SUCCEEDED', 'MATCH_REQUEST',
					       :matchId, statement_timestamp()
					FROM generate_series(1, 31) n
					RETURNING id
				)
				INSERT INTO notifications (user_id, event_id, type, title, body, created_at, expires_at)
				SELECT :user, id, 'MATCH_SUCCEEDED', '알림', '페이지 테스트', statement_timestamp(),
				       statement_timestamp() + interval '30 days'
				FROM new_events
				""").param("matchId", requestId).param("user", FIRST_USER_ID).update();
		var firstPage = mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(30))
				.andReturn().getResponse();
		var page = tools.jackson.databind.json.JsonMapper.shared().readTree(firstPage.getContentAsString());
		long cursor = page.path("nextBeforeId").asLong();
		assertEquals(cursor, page.path("notifications").get(29).path("id").asLong());
		long oldest = jdbc.sql("SELECT min(id) FROM notifications WHERE user_id=:user AND expires_at > statement_timestamp()")
				.param("user", FIRST_USER_ID).query(Long.class).single();
		mvc.perform(get("/api/v1/notifications").param("beforeId", Long.toString(cursor))
						.header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(1))
				.andExpect(jsonPath("$.notifications[0].id").value(oldest))
				.andExpect(jsonPath("$.nextBeforeId").doesNotExist());
		String clientMessageId = UUID.randomUUID().toString();
		mvc.perform(post("/api/v1/chat-rooms/" + roomId + "/messages")
				.header("Authorization", authorization(FIRST_USER_ID)).contentType("application/json")
				.content("{\"clientMessageId\":\"" + clientMessageId + "\",\"content\":\"안녕하세요\"}"))
				.andExpect(status().isCreated());
		mvc.perform(get("/api/v1/chat-rooms/" + roomId + "/messages")
				.header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.messages[0].content").value("안녕하세요"));
	}

	@Test
	void addsAJoiningGroupMemberToAnActiveOfficialChat() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long groupRoomId = jdbc.sql("INSERT INTO group_chat_rooms (group_id,created_at) VALUES (:group,statement_timestamp()) RETURNING id")
				.param("group", requesterGroup).query(Long.class).single();
		jdbc.sql("INSERT INTO group_chat_members (chat_room_id,user_id,joined_at,created_at) VALUES (:room,:user,statement_timestamp(),statement_timestamp())")
				.param("room", groupRoomId).param("user", FIRST_USER_ID).update();
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 4, "APPROVE").andExpect(status().isCreated());
		MvcResult invitation = mvc.perform(post("/api/v1/groups/{groupId}/invitations", requesterGroup)
				.header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isCreated()).andReturn();
		String token = tools.jackson.databind.json.JsonMapper.shared().readTree(invitation.getResponse().getContentAsString())
				.path("token").asText();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", authorization(FIRST_USER_ID + 5)))
				.andExpect(status().isCreated());

		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_members member JOIN group_chat_rooms room ON room.id=member.chat_room_id WHERE room.match_request_id=:id AND member.user_id=:user AND member.left_at IS NULL")
				.param("id", requestId).param("user", FIRST_USER_ID + 5).query(Integer.class).single());
	}

	@Test
	void endsOfficialChatWhenOneMatchedGroupLosesItsLastActiveParticipant() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 4, "APPROVE").andExpect(status().isCreated());

		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
				"/api/v1/groups/{groupId}/members/me", targetGroup)
				.header("Authorization", authorization(FIRST_USER_ID + 4)))
				.andExpect(status().isNoContent());
		assertEquals("MATCHED", matchRequestStatus(requestId));
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete(
				"/api/v1/groups/{groupId}/members/me", targetGroup)
				.header("Authorization", authorization(FIRST_USER_ID + 3)))
				.andExpect(status().isNoContent());

		assertEquals("ENDED", matchRequestStatus(requestId));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_rooms WHERE match_request_id=:id AND closed_at IS NOT NULL")
				.param("id", requestId).query(Integer.class).single());
		mvc.perform(get("/api/v1/chat-rooms").header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$[?(@.matchRequestId == " + requestId + ")]").doesNotExist());
	}

	@Test
	void voluntaryDepartureKeepsGroupMembershipAndClosesTheRoomOnlyWhenOneSideIsEmpty() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 4, "APPROVE").andExpect(status().isCreated());
		long roomId = jdbc.sql("SELECT id FROM group_chat_rooms WHERE match_request_id=:id")
				.param("id", requestId).query(Long.class).single();
		String sender = authorization(FIRST_USER_ID);
		String departing = authorization(FIRST_USER_ID + 4);
		String path = "/api/v1/chat-rooms/{roomId}/participants/me";
		String previewPath = path + "/leave-preview";
		mvc.perform(get(previewPath, roomId).header("Authorization", departing))
				.andExpect(status().isOk()).andExpect(jsonPath("$.closesRoom").value(false));

		mvc.perform(post("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", sender)
						.contentType("application/json")
						.content("{\"clientMessageId\":\"" + UUID.randomUUID() + "\",\"content\":\"official chat fixture\"}"))
				.andExpect(status().isCreated());
		long messageId = jdbc.sql("SELECT id FROM chat_messages WHERE chat_room_id=:roomId")
				.param("roomId", roomId).query(Long.class).single();
		var png = new java.io.ByteArrayOutputStream();
		javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB), "PNG", png);
		var photo = new org.springframework.mock.web.MockMultipartFile("photos", "fixture.png", "image/png", png.toByteArray());
		var photoSent = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.multipart("/api/v1/chat-rooms/{roomId}/photo-messages", roomId).file(photo)
				.param("clientMessageId", UUID.randomUUID().toString()).header("Authorization", sender))
				.andExpect(status().isCreated()).andReturn().getResponse();
		long photoMessageId = tools.jackson.databind.json.JsonMapper.shared().readTree(photoSent.getContentAsString()).path("id").asLong();
		String photoPath = "/api/v1/chat-rooms/{roomId}/messages/{messageId}/photos/{position}";
		mvc.perform(get(photoPath, roomId, photoMessageId, 1).header("Authorization", departing)).andExpect(status().isOk());
		var searchPath = "/api/v1/chat-rooms/{roomId}/messages/search";
		var sourcePath = "/api/v1/chat-rooms/{roomId}/messages/{messageId}";
		mvc.perform(get(searchPath, roomId).header("Authorization", departing).param("keyword", "fixture"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.messages[0].id").value(messageId));
		mvc.perform(get(sourcePath, roomId, messageId).header("Authorization", departing)).andExpect(status().isOk());

		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			java.util.concurrent.Callable<Integer> leave = () -> {
				start.await();
				return mvc.perform(delete(path, roomId).header("Authorization", departing))
						.andReturn().getResponse().getStatus();
			};
			var first = executor.submit(leave);
			var second = executor.submit(leave);
			start.countDown();
			assertEquals(java.util.Set.of(204, 404),
					java.util.Set.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)));
		}
		assertEquals("MATCHED", matchRequestStatus(requestId));
		mvc.perform(delete(path, roomId).header("Authorization", departing)).andExpect(status().isNotFound());
		mvc.perform(get(searchPath, roomId).header("Authorization", departing).param("keyword", "fixture"))
				.andExpect(status().isNotFound());
		mvc.perform(get(sourcePath, roomId, messageId).header("Authorization", departing)).andExpect(status().isNotFound());
		mvc.perform(get(searchPath, roomId).header("Authorization", sender).param("keyword", "fixture"))
				.andExpect(status().isOk());

		String invitePath = "/api/v1/chat-rooms/{roomId}/participants/{userId}";
		long targetUserId = FIRST_USER_ID + 4;
		mvc.perform(put("/api/v1/notifications/push-token").header("Authorization", departing)
				.contentType("application/json").content("{\"token\":\"reinvite-device\",\"platform\":\"ANDROID\"}"))
				.andExpect(status().isNoContent());
		String secondDevice = authorization(targetUserId);
		mvc.perform(put("/api/v1/notifications/push-token").header("Authorization", secondDevice)
				.contentType("application/json").content("{\"token\":\"reinvite-revoked-device\",\"platform\":\"ANDROID\"}"))
				.andExpect(status().isNoContent());
		mvc.perform(put("/api/v1/notifications/push-token").header("Authorization", authorization(targetUserId))
				.contentType("application/json").content("{\"token\":\"reinvite-delayed-device\",\"platform\":\"ANDROID\"}"))
				.andExpect(status().isNoContent());
		mvc.perform(put(invitePath, roomId, targetUserId).header("Authorization", sender))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CHAT_REINVITE_FORBIDDEN"));
		String sameGroupParticipant = authorization(FIRST_USER_ID + 3);
		String candidatesPath = "/api/v1/chat-rooms/{roomId}/reinvite-candidates";
		mvc.perform(get(candidatesPath, roomId).header("Authorization", sameGroupParticipant))
				.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].userId").value(targetUserId))
				.andExpect(jsonPath("$[0].gender").doesNotExist())
				.andExpect(jsonPath("$[0].region").doesNotExist());
		mvc.perform(get(candidatesPath, roomId).header("Authorization", sender))
				.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
		mvc.perform(get(candidatesPath, roomId).header("Authorization", departing)).andExpect(status().isNotFound());
		var inviteStart = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			java.util.concurrent.Callable<Integer> reinvite = () -> {
				inviteStart.await();
				return mvc.perform(put(invitePath, roomId, targetUserId).header("Authorization", sameGroupParticipant))
						.andReturn().getResponse().getStatus();
			};
			var first = executor.submit(reinvite);
			var second = executor.submit(reinvite);
			inviteStart.countDown();
			assertEquals(204, first.get(10, TimeUnit.SECONDS));
			assertEquals(204, second.get(10, TimeUnit.SECONDS));
		}
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_members WHERE chat_room_id=:room AND user_id=:user AND left_at IS NULL")
				.param("room", roomId).param("user", targetUserId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM notifications WHERE type='CHAT_REINVITED' AND target_id=:room AND user_id=:user")
				.param("room", roomId).param("user", targetUserId).query(Integer.class).single());
		assertEquals(3, jdbc.sql("SELECT count(*) FROM notification_push_deliveries").query(Integer.class).single());
		verifyReinviteDeliveryLeaseExpiry();
		mvc.perform(post("/api/v1/auth/logouts").header("Authorization", secondDevice)).andExpect(status().isNoContent());
		when(fcm.send(eq("reinvite-device"), anyLong(), anyString(), anyString(), anyLong())).thenReturn(
				new FcmPushClient.Result(FcmPushClient.Outcome.RETRY, Duration.ofMinutes(2)),
				new FcmPushClient.Result(FcmPushClient.Outcome.UNREGISTERED, Duration.ZERO));
		when(fcm.send(eq("reinvite-delayed-device"), anyLong(), anyString(), anyString(), anyLong())).thenReturn(
				new FcmPushClient.Result(FcmPushClient.Outcome.RETRY, Duration.ofMinutes(15)));
		pushDelivery.deliverPending();
		verify(fcm).send(eq("reinvite-delayed-device"), anyLong(), anyString(), anyString(), anyLong());
		assertEquals("reinvite-device", jdbc.sql("""
				SELECT t.push_token FROM notification_push_deliveries d
				JOIN user_push_tokens t ON t.id = d.push_token_id
				WHERE d.available_at > now() + interval '1 minute'
				""").query(String.class).single());
		jdbc.sql("UPDATE notification_push_deliveries SET available_at=now()").update();
		pushDelivery.deliverPending();
		verify(fcm, times(2)).send(eq("reinvite-device"), anyLong(), anyString(), anyString(), anyLong());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM notification_push_deliveries").query(Integer.class).single());
		assertFalse(jdbc.sql("SELECT is_active FROM user_push_tokens WHERE push_token='reinvite-device'")
				.query(Boolean.class).single());
		mvc.perform(get("/api/v1/notifications").header("Authorization", departing))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.notifications[0].type").value("CHAT_REINVITED"))
				.andExpect(jsonPath("$.notifications[0].chatRoomId").value(roomId));
		mvc.perform(get(candidatesPath, roomId).header("Authorization", sameGroupParticipant))
				.andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
		mvc.perform(get(searchPath, roomId).header("Authorization", departing).param("keyword", "fixture"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.messages").isEmpty());
		mvc.perform(get(sourcePath, roomId, messageId).header("Authorization", departing)).andExpect(status().isNotFound());
		mvc.perform(delete(path, roomId).header("Authorization", departing)).andExpect(status().isNoContent());
		String lastParticipant = authorization(FIRST_USER_ID + 3);
		mvc.perform(delete(path, roomId).header("Authorization", lastParticipant).param("expectedClosure", "false"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CHAT_ROOM_LEAVE_STATE_CHANGED"));
		mvc.perform(get(previewPath, roomId).header("Authorization", lastParticipant))
				.andExpect(status().isOk()).andExpect(jsonPath("$.closesRoom").value(true));
		assertEquals("MATCHED", matchRequestStatus(requestId));
		mvc.perform(delete(path, roomId).header("Authorization", lastParticipant).param("expectedClosure", "true"))
				.andExpect(status().isNoContent());
		assertEquals("ENDED", matchRequestStatus(requestId));
		assertEquals(2, jdbc.sql("SELECT count(*) FROM group_members WHERE group_id=:id AND left_at IS NULL")
				.param("id", targetGroup).query(Integer.class).single());
		mvc.perform(get(sourcePath, roomId, messageId).header("Authorization", sender)).andExpect(status().isNotFound());
		mvc.perform(get(photoPath, roomId, photoMessageId, 1).header("Authorization", sender)).andExpect(status().isNotFound());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM chat_message_images WHERE message_id=:id")
				.param("id", photoMessageId).query(Integer.class).single());
		assertEquals(2, jdbc.sql("""
				SELECT count(*) FROM chat_messages WHERE chat_room_id=:room AND is_deleted
					AND content IS NULL AND image_count=0 AND image_digest IS NULL
				""").param("room", roomId).query(Integer.class).single());
		mvc.perform(put(invitePath, roomId, targetUserId).header("Authorization", sender)).andExpect(status().isNotFound());
		mvc.perform(get(candidatesPath, roomId).header("Authorization", sender)).andExpect(status().isNotFound());
		mvc.perform(get("/api/v1/notifications").header("Authorization", departing))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].type").value("CHAT_REINVITED"))
				.andExpect(jsonPath("$.notifications[0].chatRoomId").doesNotExist());
		mvc.perform(get("/api/v1/notifications").header("Authorization", sender))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].type").value("CHAT_ROOM_CLOSED"))
				.andExpect(jsonPath("$.notifications[0].chatRoomId").doesNotExist());
		assertEquals(List.of(FIRST_USER_ID, FIRST_USER_ID + 1, FIRST_USER_ID + 3), jdbc.sql("""
				SELECT n.user_id FROM notifications n JOIN notification_events e ON e.id=n.event_id
				WHERE e.event_key='CHAT_ROOM_CLOSED:' || :id ORDER BY n.user_id
				""").param("id", requestId).query(Long.class).list());
	}

	private void verifyReinviteDeliveryLeaseExpiry() {
		var transactions = new TransactionTemplate(transactionManager);
		var now = jdbc.sql("SELECT date_trunc('second', now()) + interval '1 second'").query(Instant.class).single();
		var deadline = now.plusSeconds(180);
		var leaseId = UUID.randomUUID();
		var nextLeaseId = UUID.randomUUID();
		transactions.executeWithoutResult(status -> {
			long deliveryId = pushDeliveries.claim(now, deadline, leaseId).orElseThrow().getId();
			assertTrue(pushDeliveries.findDeliverable(deliveryId, leaseId, deadline.minusSeconds(1)).isPresent());
			assertTrue(pushDeliveries.findDeliverable(deliveryId, leaseId, deadline).isEmpty());
			assertEquals(0, pushDeliveries.complete(deliveryId, leaseId, deadline));
			pushDeliveries.retry(deliveryId, leaseId, deadline, deadline.plusSeconds(600));
			// The other device must remain pending while this expired claim is reclaimed.
			jdbc.sql("UPDATE notification_push_deliveries SET available_at = :deadline WHERE id <> :id")
					.param("deadline", java.sql.Timestamp.from(deadline.plusSeconds(1))).param("id", deliveryId).update();
			assertEquals(deliveryId, pushDeliveries.claim(deadline, deadline.plusSeconds(180), nextLeaseId).orElseThrow().getId());
			assertTrue(pushDeliveries.findDeliverable(deliveryId, nextLeaseId, deadline).isPresent());
			assertEquals(0, pushDeliveries.complete(deliveryId, leaseId, deadline));
			jdbc.sql("""
					UPDATE notifications SET expires_at = :expiresAt
					WHERE id = (SELECT notification_id FROM notification_push_deliveries WHERE id = :id)
					""").param("expiresAt", java.sql.Timestamp.from(deadline.plusSeconds(12).plusMillis(500)))
					.param("id", deliveryId).update();
			assertEquals(12, pushDeliveries.findDeliverable(deliveryId, nextLeaseId, deadline)
					.orElseThrow().getRemainingSeconds());
			assertEquals(0, pushDeliveries.findDeliverable(deliveryId, nextLeaseId, deadline.plusSeconds(12))
					.orElseThrow().getRemainingSeconds());
			assertTrue(pushDeliveries.findDeliverable(deliveryId, nextLeaseId, deadline.plusSeconds(13)).isEmpty());
			status.setRollbackOnly();
		});
	}

	@Test
	void rejectsVoteChangesAfterMatchSucceeds() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);

		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 2, "APPROVE").andExpect(status().isCreated());
		assertEquals("MATCHED", matchRequestStatus(requestId));

		castVote(requestId, FIRST_USER_ID + 1, "REJECT").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("MATCH_VOTE_CLOSED"));
		assertEquals("APPROVE", jdbc.sql("SELECT choice FROM match_votes WHERE user_id=:user")
				.param("user", FIRST_USER_ID + 1).query(String.class).single());
	}

	@Test
	void serializesConcurrentLastApprovalsAndCompletesTheMatchOnce() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		addMember(targetGroup, FIRST_USER_ID + 5);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 4, "APPROVE").andExpect(status().isCreated());

		var start = new CountDownLatch(1);
		String requesterAuthorization = authorization(FIRST_USER_ID + 2);
		String targetAuthorization = authorization(FIRST_USER_ID + 5);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var requesterApproval = executor.submit(() -> voteWhenReleased(start, requestId,
					requesterAuthorization, "APPROVE"));
			var targetApproval = executor.submit(() -> voteWhenReleased(start, requestId,
					targetAuthorization, "APPROVE"));
			start.countDown();
			assertEquals(List.of(201, 201), List.of(requesterApproval.get(), targetApproval.get()).stream().sorted().toList());
		}

		assertEquals("MATCHED", matchRequestStatus(requestId));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM group_chat_rooms WHERE match_request_id=:id AND room_type='OFFICIAL'")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(6, jdbc.sql("SELECT count(*) FROM group_chat_members member JOIN group_chat_rooms room ON room.id=member.chat_room_id WHERE room.match_request_id=:id AND member.left_at IS NULL")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_success_events WHERE match_request_id=:id")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM notification_events WHERE event_key='MATCH_SUCCEEDED:' || :id")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(6, jdbc.sql("""
				SELECT count(DISTINCT n.user_id) FROM notifications n
				JOIN notification_events e ON e.id=n.event_id WHERE e.event_key='MATCH_SUCCEEDED:' || :id
				""").param("id", requestId).query(Integer.class).single());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id=:id AND status='PASSED'")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(2, jdbc.sql("""
				SELECT count(*) FROM match_vote_groups g JOIN match_requests r ON r.id=g.match_request_id
				WHERE g.match_request_id=:id AND g.passed_at=r.vote_ended_at
				""").param("id", requestId).query(Integer.class).single());
	}

	@Test
	void startsOneRequestAndBothGroupsVotingWithEligibleMemberSnapshots() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		String authorization = authorization(FIRST_USER_ID);

		MvcResult result = mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("VOTING"))
				.andReturn();
		long matchRequestId = tools.jackson.databind.json.JsonMapper.shared().readTree(result.getResponse().getContentAsString())
				.path("matchRequestId").asLong();

		assertEquals(requesterGroup, jdbc.sql("SELECT requester_group_id FROM match_requests WHERE id=:id")
				.param("id", matchRequestId).query(Long.class).single());
		assertEquals(targetGroup, jdbc.sql("SELECT target_group_id FROM match_requests WHERE id=:id")
				.param("id", matchRequestId).query(Long.class).single());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id=:id AND status='VOTING'")
				.param("id", matchRequestId).query(Integer.class).single());
		assertEquals(4, jdbc.sql("""
				SELECT count(*) FROM match_vote_eligibilities eligibility
				JOIN match_vote_groups vote_group ON vote_group.id=eligibility.match_vote_group_id
				WHERE vote_group.match_request_id=:id AND eligibility.is_eligible
				""").param("id", matchRequestId).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_requests WHERE id=:id AND expires_at=started_at + interval '24 hours'")
				.param("id", matchRequestId).query(Integer.class).single());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].type").value("MATCH_VOTING_STARTED"))
				.andExpect(jsonPath("$.notifications[0].matchRequestId").value(matchRequestId));
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID + 2)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].matchRequestId").value(matchRequestId));
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID + 5)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications").isEmpty());
		mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization))
				.andExpect(status().isConflict());
		assertEquals(4, jdbc.sql("""
				SELECT count(*) FROM notifications n JOIN notification_events e ON e.id=n.event_id
				WHERE e.event_key='MATCH_VOTING_STARTED:' || :id
				""").param("id", matchRequestId).query(Integer.class).single());
	}

	@Test
	void usesThePersistedCurrentGroupWhenApplyingToAnotherGroup() throws Exception {
		long selectedGroup = createGroup(FIRST_USER_ID);
		addMember(selectedGroup, FIRST_USER_ID);
		addMember(selectedGroup, FIRST_USER_ID + 1);
		long moreRecentlyJoinedGroup = createGroup(FIRST_USER_ID + 2);
		addMember(moreRecentlyJoinedGroup, FIRST_USER_ID);
		addMember(moreRecentlyJoinedGroup, FIRST_USER_ID + 3);
		long targetGroup = createGroup(FIRST_USER_ID + 4);
		addMember(targetGroup, FIRST_USER_ID + 4);
		addMember(targetGroup, FIRST_USER_ID + 5);
		String authorization = authorization(FIRST_USER_ID);
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.put("/api/v1/users/me/groups/selected").header("Authorization", authorization)
				.contentType("application/json").content("{\"groupId\":" + selectedGroup + "}"))
			.andExpect(status().isOk());

		MvcResult result = mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization)).andReturn();
		assertEquals(201, result.getResponse().getStatus(), result.getResponse().getContentAsString());
		long requestId = tools.jackson.databind.json.JsonMapper.shared().readTree(result.getResponse().getContentAsString())
				.path("matchRequestId").asLong();

		assertEquals(selectedGroup, jdbc.sql("SELECT requester_group_id FROM match_requests WHERE id=:id")
				.param("id", requestId).query(Long.class).single());
	}

	@Test
	void excludesMembersSharedByBothGroupsFromTheInitialVotingSnapshot() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 4);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);

		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		assertEquals(4, jdbc.sql("""
				SELECT count(*) FROM match_vote_eligibilities eligibility
				JOIN match_vote_groups vote_group ON vote_group.id=eligibility.match_vote_group_id
				WHERE vote_group.match_request_id=:id AND eligibility.is_eligible
				""").param("id", requestId).query(Integer.class).single());
		assertEquals(0, jdbc.sql("""
				SELECT count(*) FROM match_vote_eligibilities eligibility
				JOIN match_vote_groups vote_group ON vote_group.id=eligibility.match_vote_group_id
				WHERE vote_group.match_request_id=:id AND eligibility.user_id=:user AND eligibility.is_eligible
				""").param("id", requestId).param("user", FIRST_USER_ID + 4).query(Integer.class).single());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID + 4)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(1))
				.andExpect(jsonPath("$.notifications[0].type").value("MATCH_VOTING_STARTED"));
	}

	@Test
	void leavingInvalidatesEligibilityAndFailsRequestWhenFewerThanTwoRemain() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		registerMatchPushDevice(FIRST_USER_ID + 2, "failed-device");
		registerMatchPushDevice(FIRST_USER_ID + 1, "departed-device");
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		mvc.perform(post(votePath(requestId)).header("Authorization", authorization(FIRST_USER_ID + 1))
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());

		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.delete("/api/v1/groups/{groupId}/members/me", requesterGroup)
				.header("Authorization", authorization(FIRST_USER_ID + 1)))
				.andExpect(status().isNoContent());

		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_vote_eligibilities e JOIN match_vote_groups g ON g.id=e.match_vote_group_id WHERE g.match_request_id=:id AND e.user_id=:user AND NOT e.is_eligible AND e.invalid_reason='GROUP_LEFT'")
				.param("id", requestId).param("user", FIRST_USER_ID + 1).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_votes v JOIN match_vote_groups g ON g.id=v.match_vote_group_id WHERE g.match_request_id=:id AND v.user_id=:user")
				.param("id", requestId).param("user", FIRST_USER_ID + 1).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_requests WHERE id=:id AND status='FAILED' AND failure_reason='INSUFFICIENT_VOTERS' AND ended_at IS NOT NULL")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(3, jdbc.sql("""
				SELECT count(*) FROM notifications n JOIN notification_events e ON e.id=n.event_id
				WHERE e.event_key='MATCH_FAILED:' || :id AND n.target_id IS NULL
				""").param("id", requestId).query(Integer.class).single());
		pushDelivery.deliverPending();
		verify(fcm).send(eq("failed-device"), anyLong(),
				eq(com.domeet.backend.domain.notification.entity.NotificationType.MATCH_FAILED.title()), anyString(), anyLong());
		verify(fcm, times(1)).send(eq("failed-device"), anyLong(), anyString(), anyString(), anyLong());
		verify(fcm, times(0)).send(eq("departed-device"), anyLong(), anyString(), anyString(), anyLong());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID + 2)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(2))
				.andExpect(jsonPath("$.notifications[0].type").value("MATCH_FAILED"))
				.andExpect(jsonPath("$.notifications[0].chatRoomId").doesNotExist());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(FIRST_USER_ID + 1)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(1))
				.andExpect(jsonPath("$.notifications[0].type").value("MATCH_VOTING_STARTED"))
				.andExpect(jsonPath("$.notifications[0].matchRequestId").doesNotExist());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id=:id AND status='FAILED'")
				.param("id", requestId).query(Integer.class).single());
		addMember(requesterGroup, FIRST_USER_ID + 4);
		mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MATCH_REAPPLICATION_COOLDOWN"));
	}

	private void registerMatchPushDevice(long userId, String token) throws Exception {
		mvc.perform(put("/api/v1/notifications/push-token").header("Authorization", authorization(userId))
				.contentType("application/json").content("{\"token\":\"" + token + "\",\"platform\":\"ANDROID\"}"))
				.andExpect(status().isNoContent());
		when(fcm.send(eq(token), anyLong(), anyString(), anyString(), anyLong()))
				.thenReturn(new FcmPushClient.Result(FcmPushClient.Outcome.SENT, Duration.ZERO));
	}

	@Test
	void leavingMemberRechecksThresholdAndCompletesMatch() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 3, "APPROVE").andExpect(status().isCreated());
		assertEquals("VOTING", matchRequestStatus(requestId));

		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.delete("/api/v1/groups/{groupId}/members/me", requesterGroup)
				.header("Authorization", authorization(FIRST_USER_ID + 2)))
				.andExpect(status().isNoContent());

		assertEquals("MATCHED", matchRequestStatus(requestId));
		mvc.perform(get(voteStatusPath(requestId)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("MATCHED"));
	}

	@Test
	void withdrawalRemovesTheMembersVoteAndRecalculatesTheRemainingThreshold() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		long departingUser = FIRST_USER_ID + 2;
		castVote(requestId, departingUser, "REJECT").andExpect(status().isCreated());

		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/users/me")
				.header("Authorization", authorization(departingUser)))
				.andExpect(status().isNoContent());

		assertEquals(0L, jdbc.sql("SELECT count(*) FROM match_votes WHERE user_id=:user")
				.param("user", departingUser).query(Long.class).single());
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 3, "APPROVE").andExpect(status().isCreated());
		assertEquals("MATCHED", matchRequestStatus(requestId));
	}

	@Test
	void joiningTheOtherGroupRechecksThresholdAndCompletesMatch() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		chats.create(targetGroup, FIRST_USER_ID + 3);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 3, "APPROVE").andExpect(status().isCreated());
		assertEquals("VOTING", matchRequestStatus(requestId));

		var invitationResponse = mvc.perform(post("/api/v1/groups/{groupId}/invitations", targetGroup)
				.header("Authorization", authorization(FIRST_USER_ID + 3)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String token = tools.jackson.databind.json.JsonMapper.shared().readTree(invitationResponse).path("token").asString();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", authorization(FIRST_USER_ID + 2)))
				.andExpect(status().isCreated());

		assertEquals("MATCHED", matchRequestStatus(requestId));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_vote_eligibilities e JOIN match_vote_groups g ON g.id=e.match_vote_group_id WHERE g.match_request_id=:id AND e.user_id=:user AND NOT e.is_eligible AND e.invalid_reason='COMMON_MEMBER'")
				.param("id", requestId).param("user", FIRST_USER_ID + 2).query(Integer.class).single());
	}

	@Test
	void eligibilityChangeUsesTimeAfterWaitingForRequestLock() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 3, "APPROVE").andExpect(status().isCreated());
		var executor = Executors.newSingleThreadExecutor();
		try (var connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try {
				connection.prepareStatement("SELECT id FROM match_requests WHERE id=" + requestId + " FOR UPDATE").executeQuery().close();
				Future<Integer> leave = executor.submit(() -> leaveMember(requesterGroup, FIRST_USER_ID + 2));
				awaitDatabaseLockWait(connection);
				java.time.Instant lockReleasedAt;
				try (var statement = connection.createStatement(); var result = statement.executeQuery("SELECT statement_timestamp()")) {
					result.next();
					lockReleasedAt = result.getTimestamp(1).toInstant();
				}
				connection.commit();
				assertEquals(204, leave.get(5, java.util.concurrent.TimeUnit.SECONDS));
				var voteEndedAt = jdbc.sql("SELECT vote_ended_at FROM match_requests WHERE id=:id")
						.param("id", requestId).query(java.time.Instant.class).single();
				assertFalse(voteEndedAt.isBefore(lockReleasedAt));
			} finally {
				connection.rollback();
				executor.shutdownNow();
			}
		}
	}

	@Test
	void eligibilityChangeWaitingPastExpiryDoesNotCompleteMatch() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 2);
		long targetGroup = createGroup(FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 3);
		addMember(targetGroup, FIRST_USER_ID + 4);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		castVote(requestId, FIRST_USER_ID + 3, "APPROVE").andExpect(status().isCreated());
		var executor = Executors.newSingleThreadExecutor();
		try (var connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try {
				connection.prepareStatement("SELECT id FROM match_requests WHERE id=" + requestId + " FOR UPDATE").executeQuery().close();
				Future<Integer> leave = executor.submit(() -> leaveMember(requesterGroup, FIRST_USER_ID + 2));
				awaitDatabaseLockWait(connection);
				expireHeldRequestAndWait(connection, requestId);
				connection.commit();
				assertEquals(204, leave.get(5, java.util.concurrent.TimeUnit.SECONDS));
				assertEquals("VOTING", matchRequestStatus(requestId));
			} finally {
				connection.rollback();
				executor.shutdownNow();
			}
		}
	}

	@Test
	void leavingPastExpiryDoesNotFailRequestForInsufficientVoters() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		castVote(requestId, FIRST_USER_ID + 1, "APPROVE").andExpect(status().isCreated());
		var executor = Executors.newSingleThreadExecutor();
		try (var connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try {
				connection.prepareStatement("SELECT id FROM match_requests WHERE id=" + requestId + " FOR UPDATE").executeQuery().close();
				Future<Integer> leave = executor.submit(() -> leaveMember(requesterGroup, FIRST_USER_ID + 1));
				awaitDatabaseLockWait(connection);
				expireHeldRequestAndWait(connection, requestId);
				connection.commit();
				assertEquals(204, leave.get(5, java.util.concurrent.TimeUnit.SECONDS));
				assertEquals("VOTING", matchRequestStatus(requestId));
				assertEquals(1, jdbc.sql("SELECT count(*) FROM match_vote_eligibilities e JOIN match_vote_groups g ON g.id=e.match_vote_group_id WHERE g.match_request_id=:id AND e.user_id=:user AND e.is_eligible")
						.param("id", requestId).param("user", FIRST_USER_ID + 1).query(Integer.class).single());
			} finally {
				connection.rollback();
				executor.shutdownNow();
			}
		}
	}

	@Test
	void joiningTheOtherGroupInvalidatesBothSnapshotsAndKeepsAnExistingVote() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		addMember(requesterGroup, FIRST_USER_ID + 4);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		chats.create(targetGroup, FIRST_USER_ID + 2);
		long requestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		mvc.perform(post(votePath(requestId)).header("Authorization", authorization(FIRST_USER_ID + 4))
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());
		var invitationResponse = mvc.perform(post("/api/v1/groups/{groupId}/invitations", targetGroup)
				.header("Authorization", authorization(FIRST_USER_ID + 2)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		String token = tools.jackson.databind.json.JsonMapper.shared().readTree(invitationResponse).path("token").asString();

		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", authorization(FIRST_USER_ID + 4)))
				.andExpect(status().isCreated());

		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_vote_eligibilities e JOIN match_vote_groups g ON g.id=e.match_vote_group_id WHERE g.match_request_id=:id AND e.user_id=:user AND NOT e.is_eligible AND e.invalid_reason='COMMON_MEMBER'")
				.param("id", requestId).param("user", FIRST_USER_ID + 4).query(Integer.class).single());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_votes v JOIN match_vote_groups g ON g.id=v.match_vote_group_id WHERE g.match_request_id=:id AND v.user_id=:user")
				.param("id", requestId).param("user", FIRST_USER_ID + 4).query(Integer.class).single());
	}

	@Test
	void storesAtMostOneInitialVotePerEligibleMemberAndVoteGroup() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		MvcResult result = mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isCreated()).andReturn();
		long matchRequestId = tools.jackson.databind.json.JsonMapper.shared().readTree(result.getResponse().getContentAsString())
				.path("matchRequestId").asLong();
		long voteGroupId = jdbc.sql("SELECT id FROM match_vote_groups WHERE match_request_id=:request AND group_id=:group")
				.param("request", matchRequestId).param("group", requesterGroup).query(Long.class).single();

		jdbc.sql("INSERT INTO match_votes (match_vote_group_id,user_id,choice) VALUES (:group,:user,'APPROVE')")
				.param("group", voteGroupId).param("user", FIRST_USER_ID).update();
		assertThrows(DuplicateKeyException.class, () -> jdbc.sql(
				"INSERT INTO match_votes (match_vote_group_id,user_id,choice) VALUES (:group,:user,'REJECT')")
				.param("group", voteGroupId).param("user", FIRST_USER_ID).update());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_votes WHERE match_vote_group_id=:group AND user_id=:user")
				.param("group", voteGroupId).param("user", FIRST_USER_ID).query(Integer.class).single());
	}

	@Test
	void databaseRejectsVoteWithoutAnEligibilitySnapshot() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		MvcResult result = mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isCreated()).andReturn();
		long matchRequestId = tools.jackson.databind.json.JsonMapper.shared().readTree(result.getResponse().getContentAsString())
				.path("matchRequestId").asLong();
		long requesterVoteGroupId = jdbc.sql("SELECT id FROM match_vote_groups WHERE match_request_id=:request AND group_id=:group")
				.param("request", matchRequestId).param("group", requesterGroup).query(Long.class).single();

		assertThrows(DataIntegrityViolationException.class, () -> jdbc.sql(
				"INSERT INTO match_votes (match_vote_group_id,user_id,choice) VALUES (:group,:user,'APPROVE')")
				.param("group", requesterVoteGroupId).param("user", FIRST_USER_ID + 2).update());
	}

	@Test
	void recordsFirstVoteWithoutReturningThePrivateChoice() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long matchRequestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		MvcResult result = mvc.perform(post(votePath(matchRequestId))
				.header("Authorization", authorization(FIRST_USER_ID + 1))
				.contentType("application/json")
				.content("{\"choice\":\"APPROVE\"}"))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.recorded").value(true))
			.andReturn();
		assertTrue(result.getResponse().getHeader("Cache-Control").contains("no-store"));
		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user AND vote.choice='APPROVE'
				""").param("request", matchRequestId).param("user", FIRST_USER_ID + 1).query(Integer.class).single());
		assertTrue(!result.getResponse().getContentAsString().contains("APPROVE"));
	}

	@Test
	void changesExistingVoteChoiceWhileRequestIsActive() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long matchRequestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		String authorization = authorization(FIRST_USER_ID + 1);

		mvc.perform(post(votePath(matchRequestId)).header("Authorization", authorization)
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());
		MvcResult changed = mvc.perform(post(votePath(matchRequestId)).header("Authorization", authorization)
				.contentType("application/json").content("{\"choice\":\"REJECT\"}"))
				.andExpect(status().isCreated()).andReturn();

		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", matchRequestId).param("user", FIRST_USER_ID + 1).query(Integer.class).single());
		assertEquals("REJECT", jdbc.sql("""
				SELECT vote.choice FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", matchRequestId).param("user", FIRST_USER_ID + 1).query(String.class).single());
		assertTrue(!changed.getResponse().getContentAsString().contains("REJECT"));
	}

	@Test
	void serializesConcurrentVoteChangesAndKeepsOneCurrentChoice() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long matchRequestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		String authorization = authorization(FIRST_USER_ID + 1);
		mvc.perform(post(votePath(matchRequestId)).header("Authorization", authorization)
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var approve = executor.submit(() -> voteWhenReleased(start, matchRequestId, authorization, "APPROVE"));
			var reject = executor.submit(() -> voteWhenReleased(start, matchRequestId, authorization, "REJECT"));
			start.countDown();
			assertEquals(List.of(201, 201), List.of(approve.get(), reject.get()).stream().sorted().toList());
		}

		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", matchRequestId).param("user", FIRST_USER_ID + 1).query(Integer.class).single());
		assertTrue(List.of("APPROVE", "REJECT").contains(jdbc.sql("""
				SELECT vote.choice FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", matchRequestId).param("user", FIRST_USER_ID + 1).query(String.class).single()));
	}

	@Test
	void rejectsUnauthenticatedAndNonEligibleMembersFromVoting() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long matchRequestId = createMatchRequest(targetGroup, FIRST_USER_ID);

		mvc.perform(post(votePath(matchRequestId)).contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isUnauthorized());
		mvc.perform(post(votePath(matchRequestId)).header("Authorization", authorization(FIRST_USER_ID + 4))
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("MATCH_VOTE_FORBIDDEN"));
	}

	@Test
	void rejectsVoteChangesAfterSessionRevocation() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long matchRequestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		String authorization = authorization(FIRST_USER_ID + 1);
		mvc.perform(post(votePath(matchRequestId)).header("Authorization", authorization)
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());
		sessions.logout(authorization);

		mvc.perform(post(votePath(matchRequestId)).header("Authorization", authorization)
				.contentType("application/json").content("{\"choice\":\"REJECT\"}"))
				.andExpect(status().isUnauthorized());
		assertEquals("APPROVE", jdbc.sql("""
				SELECT vote.choice FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", matchRequestId).param("user", FIRST_USER_ID + 1).query(String.class).single());
	}

	@Test
	void rejectsVotesForClosedOrExpiredRequests() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long closedRequestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		mvc.perform(post(votePath(closedRequestId)).header("Authorization", authorization(FIRST_USER_ID + 1))
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());
		jdbc.sql("UPDATE match_requests SET status='FAILED',failure_reason='EXPIRED',vote_ended_at=statement_timestamp(),ended_at=statement_timestamp() WHERE id=:id")
				.param("id", closedRequestId).update();
		jdbc.sql("UPDATE match_vote_groups SET status='FAILED' WHERE match_request_id=:id").param("id", closedRequestId).update();
		mvc.perform(post(votePath(closedRequestId)).header("Authorization", authorization(FIRST_USER_ID + 1))
				.contentType("application/json").content("{\"choice\":\"REJECT\"}"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MATCH_VOTE_CLOSED"));
		assertEquals("APPROVE", jdbc.sql("""
				SELECT vote.choice FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", closedRequestId).param("user", FIRST_USER_ID + 1).query(String.class).single());

		long expiredTarget = createGroup(FIRST_USER_ID + 4);
		addMember(expiredTarget, FIRST_USER_ID + 4);
		addMember(expiredTarget, FIRST_USER_ID + 5);
		long expiredRequestId = createMatchRequest(expiredTarget, FIRST_USER_ID);
		mvc.perform(post(votePath(expiredRequestId)).header("Authorization", authorization(FIRST_USER_ID + 1))
				.contentType("application/json").content("{\"choice\":\"APPROVE\"}"))
				.andExpect(status().isCreated());
		jdbc.sql("UPDATE match_requests SET started_at=statement_timestamp()-interval '2 seconds',expires_at=statement_timestamp()-interval '1 second' WHERE id=:id")
				.param("id", expiredRequestId).update();
		mvc.perform(post(votePath(expiredRequestId)).header("Authorization", authorization(FIRST_USER_ID + 1))
				.contentType("application/json").content("{\"choice\":\"REJECT\"}"))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MATCH_VOTE_CLOSED"));
		assertEquals("APPROVE", jdbc.sql("""
				SELECT vote.choice FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", expiredRequestId).param("user", FIRST_USER_ID + 1).query(String.class).single());
	}

	@Test
	void membershipChangesAfterTheDeadlinePreserveTheRequestForExpiryProcessing() throws Exception {
		long requester = createGroup(FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID);
		addMember(requester, FIRST_USER_ID + 1);
		long target = createGroup(FIRST_USER_ID + 2);
		addMember(target, FIRST_USER_ID + 2);
		addMember(target, FIRST_USER_ID + 3);
		chats.create(target, FIRST_USER_ID + 2);
		long requestId = createMatchRequest(target, FIRST_USER_ID);
		jdbc.sql("UPDATE match_requests SET started_at=statement_timestamp()-interval '1 day',expires_at=statement_timestamp() WHERE id=:id")
				.param("id", requestId).update();

		var invitation = mvc.perform(post("/api/v1/groups/{groupId}/invitations", target)
				.header("Authorization", authorization(FIRST_USER_ID + 2))).andExpect(status().isCreated()).andReturn();
		String token = tools.jackson.databind.json.JsonMapper.shared().readTree(invitation.getResponse().getContentAsString())
				.path("token").asString();
		mvc.perform(post("/api/v1/group-invitations/{token}/accept", token)
				.header("Authorization", authorization(FIRST_USER_ID))).andExpect(status().isCreated());
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.delete("/api/v1/groups/{groupId}/members/me", requester)
				.header("Authorization", authorization(FIRST_USER_ID + 1))).andExpect(status().isNoContent());

		assertEquals("VOTING", jdbc.sql("SELECT status FROM match_requests WHERE id=:id")
				.param("id", requestId).query(String.class).single());
		assertEquals(4, jdbc.sql("""
				SELECT count(*) FROM match_vote_eligibilities e JOIN match_vote_groups g ON g.id=e.match_vote_group_id
				WHERE g.match_request_id=:id AND e.is_eligible AND g.status='VOTING'
				""").param("id", requestId).query(Integer.class).single());
		assertEquals(1, expirations.expireDueRequests());
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_requests WHERE id=:id AND status='FAILED' AND failure_reason='EXPIRED'")
				.param("id", requestId).query(Integer.class).single());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM match_vote_groups WHERE match_request_id=:id AND status='FAILED'")
				.param("id", requestId).query(Integer.class).single());
	}

	@ParameterizedTest
	@ValueSource(strings = {"0", "1", "\"0\"", "\"1\""})
	void rejectsNumericVoteChoices(String choice) throws Exception {
		var voter = post(votePath(1)).header("Authorization", authorization(FIRST_USER_ID)).contentType("application/json");
		mvc.perform(voter.content("{\"choice\":" + choice + "}"))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("HTTP_400"));
	}

	@Test
	void allowsChangingVoteAndRejectsInvalidChoice() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long matchRequestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		var voter = post(votePath(matchRequestId)).header("Authorization", authorization(FIRST_USER_ID + 1))
				.contentType("application/json");

		mvc.perform(voter.content("{\"choice\":\"APPROVE\"}")).andExpect(status().isCreated());
		mvc.perform(voter.content("{\"choice\":\"REJECT\"}")).andExpect(status().isCreated());
		assertEquals("REJECT", jdbc.sql("SELECT choice FROM match_votes WHERE user_id=:user")
				.param("user", FIRST_USER_ID + 1).query(String.class).single());
		mvc.perform(post(votePath(matchRequestId)).header("Authorization", authorization(FIRST_USER_ID + 3))
				.contentType("application/json").content("{\"choice\":\"MAYBE\"}"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void serializesConcurrentInitialVotesAndKeepsOneChoice() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		long matchRequestId = createMatchRequest(targetGroup, FIRST_USER_ID);
		String authorization = authorization(FIRST_USER_ID + 1);
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> voteWhenReleased(start, matchRequestId, authorization, "APPROVE"));
			var second = executor.submit(() -> voteWhenReleased(start, matchRequestId, authorization, "REJECT"));
			start.countDown();
			List<Integer> statuses = List.of(first.get(), second.get());
			assertEquals(List.of(201, 201), statuses.stream().sorted().toList());
		}
		assertEquals(1, jdbc.sql("""
				SELECT count(*) FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", matchRequestId).param("user", FIRST_USER_ID + 1).query(Integer.class).single());
		assertTrue(List.of("APPROVE", "REJECT").contains(jdbc.sql("""
				SELECT vote.choice FROM match_votes vote
				JOIN match_vote_groups vote_group ON vote_group.id=vote.match_vote_group_id
				WHERE vote_group.match_request_id=:request AND vote.user_id=:user
				""").param("request", matchRequestId).param("user", FIRST_USER_ID + 1).query(String.class).single()));
	}

	@Test
	void requiresAuthenticationAndRejectsApplyingToCurrentGroup() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);

		mvc.perform(post(requestPath(requesterGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MATCH_REQUEST_SELF_CONFLICT"));
		mvc.perform(post(requestPath(requesterGroup + 1))).andExpect(status().isUnauthorized());
	}

	@Test
	void rejectsTargetGroupWithFewerThanTwoEligibleMembersWithoutCreatingRows() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);

		mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MATCH_VOTERS_TOO_FEW"));
		assertEquals(0, jdbc.sql("SELECT count(*) FROM match_requests").query(Integer.class).single());
	}

	@Test
	void rejectsReversePairWhileRequestIsInProgress() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);

		mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isCreated());
		mvc.perform(post(requestPath(requesterGroup)).header("Authorization", authorization(FIRST_USER_ID + 2)))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MATCH_PAIR_ALREADY_IN_PROGRESS"));
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_requests").query(Integer.class).single());
	}

	@Test
	void allowsOnlyFiveActiveRequestsPerGroup() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		String authorization = authorization(FIRST_USER_ID);
		for (int index = 0; index < 6; index++) {
			long leaderId = FIRST_USER_ID + 2 + (index * 2);
			long targetGroup = createGroup(leaderId);
			addMember(targetGroup, leaderId);
			addMember(targetGroup, leaderId + 1);
			var result = mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization));
			if (index < 5) {
				result.andExpect(status().isCreated());
			} else {
				result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MATCH_GROUP_ACTIVE_LIMIT_EXCEEDED"));
			}
		}
		assertEquals(5, jdbc.sql("SELECT count(*) FROM match_requests WHERE requester_group_id=:group AND status='VOTING'")
				.param("group", requesterGroup).query(Integer.class).single());
	}

	@Test
	void appliesSevenDayCooldownToFailedPairAndAllowsRequestAtBoundary() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		insertFailedRequest(requesterGroup, targetGroup, 6);

		mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MATCH_REAPPLICATION_COOLDOWN"));
		jdbc.sql("DELETE FROM match_requests WHERE status='FAILED' AND requester_group_id=:requester AND target_group_id=:target")
				.param("requester", requesterGroup).param("target", targetGroup).update();
		insertFailedRequest(requesterGroup, targetGroup, 7);
		mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isCreated());
	}

	@Test
	void serializesConcurrentRequestsForTheSamePair() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		String authorization = authorization(FIRST_USER_ID);
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> createWhenReleased(start, targetGroup, authorization));
			var second = executor.submit(() -> createWhenReleased(start, targetGroup, authorization(FIRST_USER_ID + 1)));
			start.countDown();
			List<Integer> statuses = List.of(first.get(), second.get());
			assertEquals(1, statuses.stream().filter(status -> status == 201).count());
			assertEquals(1, statuses.stream().filter(status -> status == 409).count());
		}
		assertEquals(1, jdbc.sql("SELECT count(*) FROM match_requests").query(Integer.class).single());
	}

	@Test
	void serializesConcurrentRequestsAtTheFiveRequestGroupLimit() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		for (int index = 0; index < 4; index++) {
			long leaderId = FIRST_USER_ID + 2 + (index * 2);
			long targetGroup = createGroup(leaderId);
			addMember(targetGroup, leaderId);
			addMember(targetGroup, leaderId + 1);
			mvc.perform(post(requestPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
					.andExpect(status().isCreated());
		}
		long firstTarget = createGroup(FIRST_USER_ID + 10);
		addMember(firstTarget, FIRST_USER_ID + 10);
		addMember(firstTarget, FIRST_USER_ID + 11);
		long secondTarget = createGroup(FIRST_USER_ID + 12);
		addMember(secondTarget, FIRST_USER_ID + 12);
		addMember(secondTarget, FIRST_USER_ID + 13);
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> createWhenReleased(start, firstTarget, authorization(FIRST_USER_ID)));
			var second = executor.submit(() -> createWhenReleased(start, secondTarget, authorization(FIRST_USER_ID + 1)));
			start.countDown();
			List<Integer> statuses = List.of(first.get(), second.get());
			assertEquals(1, statuses.stream().filter(status -> status == 201).count());
			assertEquals(1, statuses.stream().filter(status -> status == 409).count());
		}
		assertEquals(5, jdbc.sql("SELECT count(*) FROM match_requests WHERE (requester_group_id=:group OR target_group_id=:group) AND status='VOTING'")
				.param("group", requesterGroup).query(Integer.class).single());
	}

	@Test
	void reportsPairStatusFromNoneThroughVotingToMatched() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);

		mvc.perform(get(pairStatusPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
				.andExpect(jsonPath("$.selectedGroupId").value(requesterGroup))
				.andExpect(jsonPath("$.status").value("NONE"))
				.andExpect(jsonPath("$.matchRequestId").doesNotExist())
				.andExpect(jsonPath("$.reapplyAvailableAt").doesNotExist());

		long matchId = createMatchRequest(targetGroup, FIRST_USER_ID);
		mvc.perform(get(pairStatusPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID + 1)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("VOTING"))
				.andExpect(jsonPath("$.matchRequestId").value(matchId));
		// 대상 그룹 쪽에서 신청 그룹을 조회해도 같은 쌍으로 본다.
		mvc.perform(get(pairStatusPath(requesterGroup)).header("Authorization", authorization(FIRST_USER_ID + 3)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.selectedGroupId").value(targetGroup))
				.andExpect(jsonPath("$.status").value("VOTING")).andExpect(jsonPath("$.matchRequestId").value(matchId));

		castVote(matchId, FIRST_USER_ID, "APPROVE").andExpect(status().isCreated());
		castVote(matchId, FIRST_USER_ID + 2, "APPROVE").andExpect(status().isCreated());
		mvc.perform(get(pairStatusPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID + 1)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("MATCHED"))
				.andExpect(jsonPath("$.matchRequestId").value(matchId));
	}

	@Test
	void reportsCooldownUntilSevenDaysAfterFailure() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		insertFailedRequest(requesterGroup, targetGroup, 6);

		mvc.perform(get(pairStatusPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID + 1)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("COOLDOWN"))
				.andExpect(jsonPath("$.matchRequestId").doesNotExist())
				.andExpect(jsonPath("$.reapplyAvailableAt").isNotEmpty());

		jdbc.sql("DELETE FROM match_requests WHERE status='FAILED' AND requester_group_id=:requester AND target_group_id=:target")
				.param("requester", requesterGroup).param("target", targetGroup).update();
		insertFailedRequest(requesterGroup, targetGroup, 7);
		mvc.perform(get(pairStatusPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID + 1)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NONE"));
	}

	@Test
	void hidesPairStatusForOwnOrBlockedGroupsAndRejectsMissingTarget() throws Exception {
		long requesterGroup = createGroup(FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID);
		addMember(requesterGroup, FIRST_USER_ID + 1);
		long targetGroup = createGroup(FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 2);
		addMember(targetGroup, FIRST_USER_ID + 3);
		createMatchRequest(targetGroup, FIRST_USER_ID);

		mvc.perform(get(pairStatusPath(requesterGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NONE"));
		jdbc.sql("INSERT INTO user_blocks (blocker_user_id,blocked_user_id) VALUES (:blocker,:blocked)")
				.param("blocker", FIRST_USER_ID + 1).param("blocked", FIRST_USER_ID + 2).update();
		mvc.perform(get(pairStatusPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NONE"))
				.andExpect(jsonPath("$.matchRequestId").doesNotExist());

		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id").param("id", targetGroup).update();
		mvc.perform(get(pairStatusPath(targetGroup)).header("Authorization", authorization(FIRST_USER_ID)))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("MATCH_TARGET_NOT_FOUND"));
		mvc.perform(get(pairStatusPath(targetGroup))).andExpect(status().isUnauthorized());
	}

	private String pairStatusPath(long targetGroupId) {
		return "/api/v1/groups/" + targetGroupId + "/match-status";
	}

	private long createGroup(long leaderUserId) {
		return jdbc.sql("""
				INSERT INTO groups (name,region_code,leader_user_id,status,creation_request_id,creation_request_hash)
				VALUES ('매칭 그룹',:region,:leader,'ACTIVE',:requestId,:hash) RETURNING id
				""").param("region", REGION_CODE).param("leader", leaderUserId).param("requestId", UUID.randomUUID())
				.param("hash", "a".repeat(64)).query(Long.class).single();
	}

	private long seedVoteHistory(long userId, String status, String choice) {
		long myGroup = createGroup(userId);
		long otherGroup = createGroup(userId + 1);
		addMember(myGroup, userId);
		addMember(otherGroup, userId + 1);
		long requestId = jdbc.sql("""
				INSERT INTO match_requests (requester_group_id,target_group_id,requested_by,status,failure_reason,started_at,expires_at,vote_ended_at,ended_at)
				VALUES (:myGroup,:otherGroup,:userId,:status,:failureReason,'2026-12-09T00:00:00Z','2026-12-11T00:00:00Z','2026-12-10T00:00:00Z',CAST(:endedAt AS timestamptz))
				RETURNING id
				""")
				.param("myGroup", myGroup).param("otherGroup", otherGroup).param("userId", userId).param("status", status)
				.param("failureReason", "FAILED".equals(status) ? "EXPIRED" : null)
				.param("endedAt", "VOTING".equals(status) || "MATCHED".equals(status) ? null : "2026-12-10T00:00:00Z")
				.query(Long.class).single();
		long myVoteGroup = jdbc.sql("INSERT INTO match_vote_groups (match_request_id,group_id,status) VALUES (:requestId,:groupId,:status) RETURNING id")
				.param("requestId", requestId).param("groupId", myGroup)
				.param("status", "VOTING".equals(status) ? "VOTING" : "FAILED".equals(status) ? "FAILED" : "PASSED")
				.query(Long.class).single();
		jdbc.sql("INSERT INTO match_vote_groups (match_request_id,group_id,status) VALUES (:requestId,:groupId,:status)")
				.param("requestId", requestId).param("groupId", otherGroup)
				.param("status", "VOTING".equals(status) ? "VOTING" : "FAILED".equals(status) ? "FAILED" : "PASSED").update();
		long memberId = jdbc.sql("SELECT id FROM group_members WHERE group_id=:groupId AND user_id=:userId")
				.param("groupId", myGroup).param("userId", userId).query(Long.class).single();
		jdbc.sql("INSERT INTO match_vote_eligibilities (match_vote_group_id,group_member_id,user_id,is_eligible) VALUES (:voteGroup,:member,:userId,true)")
				.param("voteGroup", myVoteGroup).param("member", memberId).param("userId", userId).update();
		jdbc.sql("INSERT INTO match_votes (match_vote_group_id,user_id,choice) VALUES (:voteGroup,:userId,:choice)")
				.param("voteGroup", myVoteGroup).param("userId", userId).param("choice", choice).update();
		return requestId;
	}

	private void addMember(long groupId, long userId) {
		jdbc.sql("INSERT INTO group_members (group_id,user_id,joined_at) VALUES (:group,:user,statement_timestamp())")
				.param("group", groupId).param("user", userId).update();
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}

	private org.springframework.test.web.servlet.ResultActions castVote(long requestId, long userId, String choice) throws Exception {
		return mvc.perform(post(votePath(requestId)).header("Authorization", authorization(userId))
				.contentType("application/json").content("{\"choice\":\"" + choice + "\"}"));
	}

	private String matchRequestStatus(long requestId) {
		return jdbc.sql("SELECT status FROM match_requests WHERE id=:id")
				.param("id", requestId).query(String.class).single();
	}

	private int createWhenReleased(CountDownLatch start, long targetGroupId, String authorization) throws Exception {
		start.await();
		return mvc.perform(post(requestPath(targetGroupId)).header("Authorization", authorization)).andReturn()
				.getResponse().getStatus();
	}

	private int expireWhenReleased(CountDownLatch start) throws Exception {
		start.await();
		return expirations.expireDueRequests();
	}

	private int voteWhenReleased(CountDownLatch start, long matchRequestId, String authorization, String choice) throws Exception {
		start.await();
		return mvc.perform(post(votePath(matchRequestId)).header("Authorization", authorization)
				.contentType("application/json").content("{\"choice\":\"" + choice + "\"}"))
				.andReturn().getResponse().getStatus();
	}

	private long createMatchRequest(long targetGroupId, long userId) throws Exception {
		MvcResult result = mvc.perform(post(requestPath(targetGroupId)).header("Authorization", authorization(userId)))
				.andExpect(status().isCreated()).andReturn();
		return tools.jackson.databind.json.JsonMapper.shared().readTree(result.getResponse().getContentAsString())
				.path("matchRequestId").asLong();
	}

	private void insertFailedRequest(long requesterGroupId, long targetGroupId, int endedDaysAgo) {
		jdbc.sql("""
				INSERT INTO match_requests (requester_group_id,target_group_id,requested_by,status,failure_reason,
					started_at,expires_at,vote_ended_at,ended_at)
				VALUES (:requester,:target,:user,'FAILED','EXPIRED',
					statement_timestamp()-make_interval(days => :days)-interval '1 day',
					statement_timestamp()-make_interval(days => :days),
					statement_timestamp()-make_interval(days => :days),
					statement_timestamp()-make_interval(days => :days))
				""").param("requester", requesterGroupId).param("target", targetGroupId)
				.param("user", FIRST_USER_ID).param("days", endedDaysAgo).update();
	}

	private String requestPath(long targetGroupId) {
		return "/api/v1/groups/" + targetGroupId + "/match-requests";
	}

	private String votePath(long matchRequestId) {
		return "/api/v1/match-requests/" + matchRequestId + "/votes";
	}

	private String voteStatusPath(long matchRequestId) {
		return "/api/v1/match-requests/" + matchRequestId + "/vote-status";
	}

	private long voteGroupId(long matchRequestId, long groupId) {
		return jdbc.sql("SELECT id FROM match_vote_groups WHERE match_request_id=:request AND group_id=:group")
				.param("request", matchRequestId).param("group", groupId).query(Long.class).single();
	}

	private int leaveMember(long groupId, long userId) throws Exception {
		return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.delete("/api/v1/groups/{groupId}/members/me", groupId)
				.header("Authorization", authorization(userId)))
				.andReturn().getResponse().getStatus();
	}

	private static void awaitDatabaseLockWait(java.sql.Connection connection) throws Exception {
		long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
		while (System.nanoTime() < deadline) {
			try (var statement = connection.createStatement();
					var result = statement.executeQuery("SELECT EXISTS (SELECT 1 FROM pg_stat_activity waiter WHERE waiter.datname=current_database() AND pg_blocking_pids(waiter.pid) @> ARRAY[pg_backend_pid()])")) {
				if (result.next() && result.getBoolean(1)) return;
			}
			Thread.sleep(10);
		}
		throw new IllegalStateException("Timed out waiting for match request lock contention");
	}

	private static void expireHeldRequestAndWait(java.sql.Connection connection, long requestId) throws Exception {
		try (var statement = connection.prepareStatement("UPDATE match_requests SET expires_at=statement_timestamp()+interval '1 second' WHERE id=?")) {
			statement.setLong(1, requestId);
			statement.executeUpdate();
		}
		long remainingMillis;
		try (var statement = connection.prepareStatement("SELECT greatest(0,ceil(extract(epoch FROM expires_at-statement_timestamp())*1000))::BIGINT FROM match_requests WHERE id=?")) {
			statement.setLong(1, requestId);
			try (var result = statement.executeQuery()) {
				result.next();
				remainingMillis = result.getLong(1);
			}
		}
		Thread.sleep(remainingMillis + 100);
	}

	private void clearFixtures() {
		jdbc.sql("""
				DELETE FROM admin_audit_logs WHERE admin_id IN (
					SELECT id FROM admin_accounts WHERE user_id BETWEEN :first AND :last)
				""").param("first", FIRST_USER_ID).param("last", FIRST_USER_ID + 19).update();
		jdbc.sql("DELETE FROM user_sanctions WHERE user_id BETWEEN :first AND :last")
				.param("first", FIRST_USER_ID).param("last", FIRST_USER_ID + 19).update();
		jdbc.sql("DELETE FROM admin_accounts WHERE user_id BETWEEN :first AND :last")
				.param("first", FIRST_USER_ID).param("last", FIRST_USER_ID + 19).update();
		jdbc.sql("DELETE FROM notifications WHERE user_id BETWEEN :first AND :last")
				.param("first", FIRST_USER_ID).param("last", FIRST_USER_ID + 19).update();
		jdbc.sql("""
				DELETE FROM notification_events WHERE reference_type='CHAT_MESSAGE' AND reference_id IN (
					SELECT message.id FROM chat_messages message JOIN group_chat_rooms room ON room.id=message.chat_room_id
					LEFT JOIN match_requests r ON r.id=room.match_request_id
					JOIN groups g ON g.id IN (room.group_id, r.requester_group_id, r.target_group_id)
					WHERE g.region_code=:region)
				""").param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM chat_messages WHERE chat_room_id IN (SELECT id FROM group_chat_rooms WHERE group_id IN (SELECT id FROM groups WHERE region_code=:region))")
				.param("region", REGION_CODE).update();
		jdbc.sql("""
				DELETE FROM notification_events WHERE reference_type='CHAT_PARTICIPATION' AND reference_id IN (
					SELECT p.id FROM group_chat_members p JOIN group_chat_rooms room ON room.id=p.chat_room_id
					JOIN match_requests r ON r.id=room.match_request_id
					JOIN groups g ON g.id IN (r.requester_group_id, r.target_group_id)
					WHERE g.region_code=:region)
				""").param("region", REGION_CODE).update();
		jdbc.sql("""
				DELETE FROM notifications WHERE event_id IN (
					SELECT e.id FROM notification_events e JOIN match_requests r ON r.id=e.reference_id
					JOIN groups g ON g.id IN (r.requester_group_id, r.target_group_id)
					WHERE e.reference_type='MATCH_REQUEST' AND g.region_code=:region)
				""").param("region", REGION_CODE).update();
		jdbc.sql("""
				DELETE FROM notification_events WHERE reference_type='MATCH_REQUEST' AND reference_id IN (
					SELECT r.id FROM match_requests r JOIN groups g ON g.id IN (r.requester_group_id, r.target_group_id)
					WHERE g.region_code=:region)
				""").param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM user_group_contexts WHERE user_id BETWEEN :first AND :last")
				.param("first", FIRST_USER_ID).param("last", FIRST_USER_ID + 19).update();
		jdbc.sql("DELETE FROM chat_read_positions WHERE chat_room_id IN (SELECT id FROM group_chat_rooms WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region)))")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM chat_messages WHERE chat_room_id IN (SELECT id FROM group_chat_rooms WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region)))")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM match_success_events WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region))")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM group_chat_members WHERE chat_room_id IN (SELECT id FROM group_chat_rooms WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region)))")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM group_chat_rooms WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region))")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM match_votes WHERE match_vote_group_id IN (SELECT id FROM match_vote_groups WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region)))")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM match_vote_eligibilities WHERE match_vote_group_id IN (SELECT id FROM match_vote_groups WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region)))")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM match_vote_groups WHERE match_request_id IN (SELECT id FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region))")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM match_requests WHERE requester_group_id IN (SELECT id FROM groups WHERE region_code=:region) OR target_group_id IN (SELECT id FROM groups WHERE region_code=:region)")
				.param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM group_invitations WHERE group_id IN (SELECT id FROM groups WHERE region_code=:region)").param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM group_chat_members WHERE chat_room_id IN (SELECT id FROM group_chat_rooms WHERE group_id IN (SELECT id FROM groups WHERE region_code=:region))").param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM group_chat_rooms WHERE group_id IN (SELECT id FROM groups WHERE region_code=:region)").param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM group_members WHERE group_id IN (SELECT id FROM groups WHERE region_code=:region)").param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM groups WHERE region_code=:region").param("region", REGION_CODE).update();
		jdbc.sql("DELETE FROM user_sessions WHERE user_id BETWEEN :first AND :last")
				.param("first", FIRST_USER_ID).param("last", FIRST_USER_ID + 19).update();
		jdbc.sql("DELETE FROM users WHERE id BETWEEN :first AND :last")
				.param("first", FIRST_USER_ID).param("last", FIRST_USER_ID + 19).update();
	}

	private boolean tableExists(String name) {
		return jdbc.sql("SELECT to_regclass(format('%I.%I', current_schema(), :name)) IS NOT NULL")
				.param("name", name).query(Boolean.class).single();
	}

	private boolean indexExists(String name) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname=current_schema() AND indexname=:name)")
				.param("name", name).query(Boolean.class).single();
	}
}
