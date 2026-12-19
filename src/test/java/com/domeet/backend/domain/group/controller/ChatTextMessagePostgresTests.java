package com.domeet.backend.domain.group.controller;

import java.util.Map;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ChatTextMessagePostgresTests extends GroupTestSupport {
	@org.springframework.beans.factory.annotation.Autowired
	com.domeet.backend.domain.chat.repository.ChatViewPresenceRepository presence;

	@Test
	void notifiesOnlyNonViewingGroupMembersOnceForTextAndPhotos() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		long roomId = roomId(groupId);
		for (long userId : new long[] {900000002, 900000003}) {
			addMember(groupId, userId);
			jdbc.sql("""
					INSERT INTO group_chat_members (chat_room_id,user_id,joined_at,created_at)
					VALUES (:room,:user,statement_timestamp(),statement_timestamp())
					""").param("room", roomId).param("user", userId).update();
		}
		mvc.perform(put("/api/v1/chat-rooms/{roomId}/views/{viewId}", roomId, UUID.randomUUID())
				.header("Authorization", authorization(900000002))).andExpect(status().isNoContent());
		String sender = authorization(900000001);
		UUID clientId = UUID.randomUUID();
		for (int attempt = 0; attempt < 2; attempt++) {
			send(roomId, sender, clientId, "private content").andExpect(status().isCreated());
		}
		var png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "PNG", png);
		var photo = new MockMultipartFile("photos", "fixture.png", "image/png", png.toByteArray());
		String photoId = UUID.randomUUID().toString();
		for (int attempt = 0; attempt < 2; attempt++) {
			mvc.perform(multipart("/api/v1/chat-rooms/{roomId}/photo-messages", roomId).file(photo)
					.param("clientMessageId", photoId).header("Authorization", sender)).andExpect(status().isCreated());
		}
		assertEquals(java.util.List.of(900000003L, 900000003L), jdbc.sql("""
				SELECT user_id FROM notifications WHERE type='CHAT_NEW_MESSAGE' AND target_id=:room ORDER BY id
				""").param("room", roomId).query(Long.class).list());
		mvc.perform(get("/api/v1/notifications").header("Authorization", authorization(900000003)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.notifications.length()").value(2))
				.andExpect(jsonPath("$.notifications[0].chatRoomId").value(roomId));
	}

	@Test
	void tracksActiveViewsPerDeviceAndExpiresOrClearsOnlyMatchingView() throws Exception {
		long userId = 900000001;
		long roomId = roomId(seedGroupWithChat(userId));
		String firstDevice = authorization(userId);
		String secondDevice = authorization(userId);
		UUID firstView = UUID.randomUUID();
		UUID secondView = UUID.randomUUID();
		String refresh = "/api/v1/chat-rooms/{roomId}/views/{viewId}";
		String clear = "/api/v1/chat-rooms/views/{viewId}";
		mvc.perform(put(refresh, roomId, firstView).header("Authorization", authorization(900000002)))
				.andExpect(status().isNotFound());
		mvc.perform(put(refresh, roomId, firstView).header("Authorization", firstDevice)).andExpect(status().isNoContent());
		mvc.perform(put(refresh, roomId, secondView).header("Authorization", secondDevice)).andExpect(status().isNoContent());
		assertEquals(java.util.List.of(userId), presence.findViewingUserIds(roomId, java.time.Instant.now()));
		mvc.perform(delete(clear, secondView).header("Authorization", firstDevice)).andExpect(status().isNoContent());
		assertEquals(2, jdbc.sql("SELECT count(*) FROM chat_view_presence WHERE view_id IN (:first,:second)")
				.param("first", firstView).param("second", secondView).query(Integer.class).single());
		mvc.perform(delete(clear, firstView).header("Authorization", firstDevice)).andExpect(status().isNoContent());
		assertEquals(java.util.List.of(userId), presence.findViewingUserIds(roomId, java.time.Instant.now()));
		var expiresAt = jdbc.sql("SELECT expires_at FROM chat_view_presence WHERE view_id=:view")
				.param("view", secondView).query(java.time.Instant.class).single();
		assertEquals(java.util.List.of(), presence.findViewingUserIds(roomId, expiresAt));
		mvc.perform(post("/api/v1/auth/logouts").header("Authorization", secondDevice)).andExpect(status().isNoContent());
		assertEquals(java.util.List.of(), presence.findViewingUserIds(roomId, java.time.Instant.now()));
	}

	@Test
	void notificationRoomTargetRequiresCurrentGroupAndChatParticipation() throws Exception {
		long userId = 900000001;
		long groupId = seedGroupWithChat(userId);
		long roomId = roomId(groupId);
		long eventId = jdbc.sql("""
				INSERT INTO notification_events (event_key,type,created_at)
				VALUES (:key,'TEST_CHAT_TARGET',statement_timestamp()) RETURNING id
				""").param("key", UUID.randomUUID().toString()).query(Long.class).single();
		try {
			jdbc.sql("""
					INSERT INTO notifications (user_id,event_id,type,title,body,target_type,target_id,created_at,expires_at)
					VALUES (:user,:event,'TEST_CHAT_TARGET','fixture','fixture','CHAT_ROOM',:room,
						statement_timestamp(),statement_timestamp()+interval '1 day')
					""").param("user", userId).param("event", eventId).param("room", roomId).update();
			String auth = authorization(userId);
			mvc.perform(get("/api/v1/notifications").header("Authorization", auth))
					.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].chatRoomId").value(roomId));
			jdbc.sql("UPDATE group_chat_rooms SET closed_at=statement_timestamp() WHERE id=:room")
					.param("room", roomId).update();
			mvc.perform(get("/api/v1/notifications").header("Authorization", auth))
					.andExpect(status().isOk()).andExpect(jsonPath("$.notifications[0].chatRoomId").doesNotExist());
		} finally {
			jdbc.sql("DELETE FROM notifications WHERE event_id=:event").param("event", eventId).update();
			jdbc.sql("DELETE FROM notification_events WHERE id=:event").param("event", eventId).update();
		}
	}

	@Test
	void sendsPhotosAtomicallyAndRevokesDownloadsAfterDeletion() throws Exception {
		long roomId = roomId(seedGroupWithChat(900000001));
		String auth = authorization(900000001);
		String clientId = UUID.randomUUID().toString();
		var png = new ByteArrayOutputStream();
		ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "PNG", png);
		var photo = new MockMultipartFile("photos", "fixture.png", "image/png", png.toByteArray());
		var sendPath = "/api/v1/chat-rooms/{roomId}/photo-messages";
		var badPhoto = new MockMultipartFile("photos", "bad.png", "image/png", new byte[] {1});
		mvc.perform(multipart(sendPath, roomId).file(photo).file(badPhoto).param("clientMessageId", clientId)
						.header("Authorization", auth)).andExpect(status().isBadRequest());
		seedReportNeighbors(roomId, "before");

		var sent = mvc.perform(multipart(sendPath, roomId).file(photo).file(photo).param("clientMessageId", clientId)
						.header("Authorization", auth))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.imageCount").value(2))
				.andReturn().getResponse();
		long messageId = JsonMapper.shared().readTree(sent.getContentAsString()).path("id").asLong();
		mvc.perform(multipart(sendPath, roomId).file(photo).file(photo).param("clientMessageId", clientId)
						.header("Authorization", auth))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(messageId));
		mvc.perform(multipart(sendPath, roomId).file(photo).param("clientMessageId", clientId)
						.header("Authorization", auth)).andExpect(status().isConflict());
		var downloadPath = "/api/v1/chat-rooms/{roomId}/messages/{messageId}/photos/{position}";
		mvc.perform(get(downloadPath, roomId, messageId, 2).header("Authorization", authorization(900000002)))
				.andExpect(status().isNotFound());
		mvc.perform(get(downloadPath, roomId, messageId, 2).header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_JPEG));
		mvc.perform(get("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", auth))
				.andExpect(status().isOk()).andExpect(jsonPath("$.messages[0].imageCount").value(2));
		seedReportNeighbors(roomId, "after");
		var reportPath = "/api/v1/chat-rooms/{roomId}/messages/{messageId}/reports";
		var reportRequest = post(reportPath, roomId, messageId).header("Authorization", auth)
				.contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"SPAM\"}");
		var receipt = mvc.perform(reportRequest).andExpect(status().isCreated())
				.andExpect(jsonPath("$.status").value("RECEIVED")).andReturn().getResponse();
		long reportId = JsonMapper.shared().readTree(receipt.getContentAsString()).path("reportId").asLong();
		assertEquals(21, jdbc.sql("SELECT count(*) FROM report_evidence WHERE report_id=:id")
				.param("id", reportId).query(Integer.class).single());
		assertEquals(11, jdbc.sql("SELECT sequence_no FROM report_evidence WHERE report_id=:id AND (snapshot_data->>'target')='true'")
				.param("id", reportId).query(Integer.class).single());
		mvc.perform(reportRequest).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REPORT_ALREADY_RECEIVED"));
		mvc.perform(delete("/api/v1/chat-rooms/{roomId}/messages/{messageId}", roomId, messageId)
				.header("Authorization", auth)).andExpect(status().isNoContent());
		mvc.perform(get(downloadPath, roomId, messageId, 2).header("Authorization", auth))
				.andExpect(status().isNotFound());
		assertEquals(0, jdbc.sql("SELECT count(*) FROM chat_message_images WHERE message_id=:id")
				.param("id", messageId).query(Integer.class).single());
		assertEquals(2, jdbc.sql("""
				SELECT count(*) FROM report_evidence_images i JOIN report_evidence e ON e.id=i.evidence_id
				WHERE e.report_id=:id AND (e.snapshot_data->>'target')='true'
				""").param("id", reportId).query(Integer.class).single());
		mvc.perform(reportRequest).andExpect(status().isNotFound());
		var many = multipart(sendPath, roomId).param("clientMessageId", UUID.randomUUID().toString())
				.header("Authorization", auth);
		for (int i = 0; i < 10; i++) {
			many.file(photo);
		}
		mvc.perform(many).andExpect(status().isCreated()).andExpect(jsonPath("$.imageCount").value(10));
		mvc.perform(many.file(photo)).andExpect(status().isBadRequest());
	}

	private void seedReportNeighbors(long roomId, String content) {
		jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id,sender_participant_id,client_message_id,content,created_at)
				SELECT p.chat_room_id,p.id,gen_random_uuid(),:content,statement_timestamp()
				FROM group_chat_members p CROSS JOIN generate_series(1,11) WHERE p.chat_room_id=:room
				""").param("room", roomId).param("content", content).update();
	}
	@Test
	void sendsTextAndReturnsTheOriginalResultOnRetry() throws Exception {
		long roomId = roomId(seedGroupWithChat(900000001));
		String auth = authorization(900000001);
		UUID clientId = UUID.randomUUID();
		var original = send(roomId, auth, clientId, "first message")
				.andExpect(status().isCreated()).andExpect(jsonPath("$.content").value("first message"))
				.andReturn().getResponse().getContentAsString();
		var repeated = send(roomId, auth, clientId, "first message").andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString();
		assertEquals(original, repeated);
		send(roomId, auth, clientId, "different").andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CHAT_MESSAGE_ID_CONFLICT"));
		assertEquals(1, countMessages(roomId));
	}

	@Test
	void rejectsNonMembersFormerParticipantsClosedGroupsAndInvalidTokens() throws Exception {
		long groupId = seedGroupWithChat(900000001);
		long roomId = roomId(groupId);
		String leader = authorization(900000001);
		UUID clientId = UUID.randomUUID();
		send(roomId, authorization(900000002), clientId, "hello").andExpect(status().isNotFound());
		send(roomId, "Bearer invalid", clientId, "hello").andExpect(status().isUnauthorized());
		jdbc.sql("UPDATE group_chat_members SET left_at=statement_timestamp() WHERE chat_room_id=:id")
				.param("id", roomId).update();
		send(roomId, leader, clientId, "hello").andExpect(status().isNotFound());

		long closedGroup = seedGroupWithChat(900000001);
		jdbc.sql("UPDATE groups SET status='DISBANDED', disbanded_at=statement_timestamp() WHERE id=:id")
				.param("id", closedGroup).update();
		send(roomId(closedGroup), leader, clientId, "hello").andExpect(status().isNotFound());
		assertEquals(0, countMessages(roomId));
	}

	@Test
	void storesOneMessageForConcurrentRetriesAndRejectsCrossRoomSenderReferences() throws Exception {
		long roomId = roomId(seedGroupWithChat(900000001));
		long otherRoom = roomId(seedGroupWithChat(900000002));
		String auth = authorization(900000001);
		UUID clientId = UUID.randomUUID();
		var start = new CountDownLatch(1);
		try (var executor = Executors.newFixedThreadPool(2)) {
			java.util.concurrent.Callable<String> request = () -> {
				if (!start.await(5, TimeUnit.SECONDS)) {
					throw new IllegalStateException("Timed out waiting for concurrent send");
				}
				return send(roomId, auth, clientId, "hello").andExpect(status().isCreated())
						.andReturn().getResponse().getContentAsString();
			};
			var first = executor.submit(request);
			var second = executor.submit(request);
			start.countDown();
			assertEquals(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS));
		}
		assertEquals(1, countMessages(roomId));
		assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () -> jdbc.sql("""
				INSERT INTO chat_messages (chat_room_id, sender_participant_id, client_message_id, content, created_at)
				SELECT :roomId, id, :clientId, 'wrong room', statement_timestamp() FROM group_chat_members
				WHERE chat_room_id=:otherRoom
				""").param("roomId", roomId).param("clientId", UUID.randomUUID()).param("otherRoom", otherRoom).update());
		send(roomId, auth, UUID.randomUUID(), " \t").andExpect(status().isBadRequest());
		assertEquals(1, countMessages(roomId));
	}

	private String authorization(long userId) {
		return "Bearer " + sessions.issue(userId).accessToken();
	}

	private long roomId(long groupId) {
		return jdbc.sql("SELECT id FROM group_chat_rooms WHERE group_id=:id").param("id", groupId).query(Long.class).single();
	}

	private int countMessages(long roomId) {
		return jdbc.sql("SELECT count(*) FROM chat_messages WHERE chat_room_id=:id").param("id", roomId).query(Integer.class).single();
	}

	private ResultActions send(long roomId, String auth, UUID clientId, String content) throws Exception {
		return mvc.perform(post("/api/v1/chat-rooms/{roomId}/messages", roomId).header("Authorization", auth)
				.contentType(MediaType.APPLICATION_JSON)
				.content(JsonMapper.shared().writeValueAsString(Map.of("clientMessageId", clientId, "content", content))));
	}
}
