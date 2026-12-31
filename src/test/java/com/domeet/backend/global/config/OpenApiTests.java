package com.domeet.backend.global.config;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "DOMEET_API_DOCS_ENABLED=true")
@AutoConfigureMockMvc
class OpenApiTests {

	private static final String LOGIN = "/api/v1/auth/social-logins";
	private static final String TERMS = "/api/v1/auth/signup/terms-consents";
	private static final String IDENTITY = "/api/v1/auth/signup/identity-verifications";

	@Autowired
	private MockMvc mvc;

	@Test
	void documentsOnlyImplementedOperationsWithTheirActualResponses() throws Exception {
		JsonNode document = document();
		assertEquals(Set.of(LOGIN, "/api/v1/auth/social-login-attempts", "/api/v1/auth/social-accounts", "/api/v1/auth/social-account-link-attempts", "/api/v1/auth/social-account-link-reauthentications", "/api/v1/auth/social-account-links", "/api/v1/auth/token-refreshes", "/api/v1/auth/logouts", TERMS, IDENTITY, IDENTITY + "/{id}/confirm", "/api/v1/terms", "/api/v1/terms/privacy-policy",
				"/api/v1/auth/all-device-logouts",
				"/api/v1/account-deletion/start", "/api/v1/account-deletion/verify", "/api/v1/account-deletion/confirm",
				"/api/v1/users/me", "/api/v1/users/profile-options",
				"/api/v1/admin/reports", "/api/v1/admin/reports/{reportId}",
				"/api/v1/admin/reports/{reportId}/evidence/{evidenceId}/images/{position}",
				"/api/v1/users/me/reports/{reportId}", "/api/v1/admin/reports/{reportId}/reviews",
				"/api/v1/admin/reports/{reportId}/no-action-resolutions",
				"/api/v1/admin/reports/{reportId}/evidence-retention-extensions",
				"/api/v1/users/{targetId}/reports", "/api/v1/groups/{targetId}/reports",
				"/api/v1/admin/users/{userId}/temporary-restrictions",
				"/api/v1/admin/users/{userId}/temporary-restrictions/{restrictionId}/releases",
				"/api/v1/users/me/temporary-restriction",
				"/api/v1/admin/users/{userId}/sanctions",
				"/api/v1/admin/reports/{reportId}/sanctions",
				"/api/v1/admin/users/{userId}/sanctions/{sanctionId}/releases",
				"/api/v1/users/me/suspension",
				"/api/v1/users/me/sanctions/{sanctionId}/appeal-identity-verifications",
				"/api/v1/users/me/sanctions/{sanctionId}/appeals",
				"/api/v1/admin/sanction-appeals",
				"/api/v1/admin/groups/{groupId}/discovery-visibility", "/api/v1/admin/session", "/api/v1/admin/sanction-appeals/{appealId}",
				"/api/v1/admin/sanction-appeals/{appealId}/extensions",
				"/api/v1/admin/sanction-appeals/{appealId}/decisions",
				"/api/v1/admin/sanction-appeals/{appealId}/attachment",
				"/api/v1/admin/sanction-appeals/{appealId}/attachment-retention-extensions",
				"/api/v1/users/me/profile", "/api/v1/users/me/profile/photo",
				"/api/v1/users/me/profile/edit-details", "/api/v1/users/me/profile/visibility",
				"/api/v1/users/me/profile/photos",
				"/api/v1/notifications", "/api/v1/notifications/unread-status",
				"/api/v1/notifications/push-token",
				"/api/v1/notifications/push-settings",
				"/api/v1/notifications/{notificationId}/read",
				"/api/v1/auth/signup/profile-photos", "/api/v1/auth/signup/profile", "/api/v1/auth/signup/completions",
				"/api/v1/auth/signup/region-resolutions", "/api/v1/groups",
				"/api/v1/groups/{groupId}", "/api/v1/groups/{groupId}/invitations", "/api/v1/group-invitations/{token}",
				"/api/v1/groups/photos", "/api/v1/groups/{groupId}/photo",
				"/api/v1/groups/{groupId}/member-profiles", "/api/v1/groups/{groupId}/member-profile-photos",
				"/api/v1/group-invitations/{token}/accept", "/api/v1/groups/{groupId}/members/me",
				"/api/v1/groups/{groupId}/management", "/api/v1/groups/{groupId}/leadership-delegations",
				"/api/v1/groups/{groupId}/leadership-delegations/pending",
				"/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/accept",
				"/api/v1/groups/{groupId}/leadership-delegations/{delegationId}/reject", "/api/v1/chat-rooms",
				"/api/v1/users/me/favorite-groups", "/api/v1/users/me/favorite-groups/{groupId}", "/api/v1/users/me/groups",
				"/api/v1/users/me/recent-groups", "/api/v1/users/me/recent-groups/{groupId}",
				"/api/v1/users/me/blocks", "/api/v1/users/me/blocks/{targetUserId}",
				"/api/v1/regions", "/api/v1/regions/{code}/boundary", "/api/v1/regions/resolve",
				"/api/v1/users/me/discover-filter", "/api/v1/users/me/discover-filter-options",
				"/api/v1/users/me/groups/selected", "/api/v1/groups/{targetGroupId}/match-requests",
				"/api/v1/chat-rooms/{roomId}/messages", "/api/v1/chat-rooms/{roomId}/read-position",
				"/api/v1/chat-rooms/{roomId}/views/{viewId}", "/api/v1/chat-rooms/views/{viewId}",
				"/api/v1/chat-rooms/{roomId}/push-settings",
				"/api/v1/chat-rooms/{roomId}/photo-messages", "/api/v1/chat-rooms/{roomId}/messages/{messageId}/photos/{position}",
				"/api/v1/chat-rooms/{roomId}/messages/{messageId}/reports",
				"/api/v1/chat-rooms/{roomId}/messages/{messageId}",
				"/api/v1/chat-rooms/{roomId}/messages/sync",
				"/api/v1/chat-rooms/{roomId}/messages/search",
				"/api/v1/chat-rooms/{roomId}/participants/me",
				"/api/v1/chat-rooms/{roomId}/participants/me/leave-preview",
				"/api/v1/chat-rooms/{roomId}/participants/{userId}",
				"/api/v1/chat-rooms/{roomId}/reinvite-candidates",
				"/api/v1/match-requests/{matchRequestId}/votes",
				"/api/v1/match-requests/{matchRequestId}/vote-status", "/api/v1/users/me/match-votes",
				"/api/v1/users/me/active-match-votes"),
				document.path("paths").propertyNames());
		assertEquals(Set.of("nickname", "profileImageKey", "bio", "region", "interests"),
				document.at("/components/schemas/MyProfileResponse/properties").propertyNames());
		assertEquals(Set.of("profile", "gender", "birthYear"),
				document.at("/components/schemas/MyProfileEditResponse/properties").propertyNames());
		assertTrue(document.at("/components/schemas/MyProfileEditResponse/properties/birthYear/readOnly").asBoolean());
		JsonNode allDeviceLogout = document.at("/paths/" + pointer("/api/v1/auth/all-device-logouts") + "/post");
		assertTrue(allDeviceLogout.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("204", "401", "500", "503"), allDeviceLogout.path("responses").propertyNames());
		JsonNode favoriteGroup = document.at("/paths/" + pointer("/api/v1/users/me/favorite-groups/{groupId}"));
		assertEquals(Set.of("put", "delete"), favoriteGroup.propertyNames());
		assertEquals(Set.of("204", "400", "401", "404", "409", "500"), favoriteGroup.path("put").path("responses").propertyNames());
		assertEquals(Set.of("204", "400", "401", "500"), favoriteGroup.path("delete").path("responses").propertyNames());
		JsonNode favoriteGroups = document.at("/paths/" + pointer("/api/v1/users/me/favorite-groups") + "/get");
		assertTrue(favoriteGroups.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("200", "400", "401", "500"), favoriteGroups.path("responses").propertyNames());
		assertEquals("#/components/schemas/FavoriteGroupsResponse",
				favoriteGroups.at("/responses/200/content/*~1*/schema/$ref").asString());
		assertEquals("no-store", favoriteGroups.at("/responses/200/headers/Cache-Control/schema/example").asString());
		JsonNode myGroups = document.at("/paths/" + pointer("/api/v1/users/me/groups") + "/get");
		assertTrue(myGroups.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("200", "401", "500"), myGroups.path("responses").propertyNames());
		JsonNode selectMyGroup = document.at("/paths/" + pointer("/api/v1/users/me/groups/selected") + "/put");
		assertTrue(selectMyGroup.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("200", "400", "401", "404", "500"), selectMyGroup.path("responses").propertyNames());
		assertEquals("#/components/schemas/SelectedGroupRequest",
				selectMyGroup.at("/requestBody/content/application~1json/schema/$ref").asString());
		JsonNode matchRequest = document.at("/paths/" + pointer("/api/v1/groups/{targetGroupId}/match-requests") + "/post");
		assertTrue(matchRequest.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("201", "400", "401", "403", "404", "409", "500"),
				matchRequest.path("responses").propertyNames());
		assertEquals("#/components/schemas/MatchRequestCreatedResponse",
				matchRequest.at("/responses/201/content/application~1json/schema/$ref").asString());
		JsonNode matchVote = document.at("/paths/" + pointer("/api/v1/match-requests/{matchRequestId}/votes") + "/post");
		assertTrue(matchVote.at("/security/0").has("accessBearer"));
		assertTrue(matchVote.path("description").asString().contains("마지막 선택으로 변경"));
		assertTrue(matchVote.path("description").asString().contains("ceil(n / 2)"));
		assertTrue(matchVote.path("description").asString().contains("양쪽 그룹"));
		assertTrue(matchVote.path("description").asString().contains("자격 변경 후에도 기준을 재판정"));
		assertTrue(matchVote.at("/responses/409/description").asString().contains("종료"));
		assertEquals(Set.of("201", "400", "401", "403", "404", "409", "500"),
				matchVote.path("responses").propertyNames());
		assertEquals("#/components/schemas/MatchVoteRequest",
				matchVote.at("/requestBody/content/application~1json/schema/$ref").asString());
		assertEquals("#/components/schemas/MatchVoteRecordedResponse",
				matchVote.at("/responses/201/content/application~1json/schema/$ref").asString());
		assertEquals(Set.of("recorded"), document.at("/components/schemas/MatchVoteRecordedResponse/properties").propertyNames());
		JsonNode matchVoteStatus = document.at("/paths/" + pointer("/api/v1/match-requests/{matchRequestId}/vote-status") + "/get");
		assertTrue(matchVoteStatus.at("/security/0").has("accessBearer"));
		assertTrue(matchVoteStatus.path("description").asString().contains("개별 선택"));
		assertTrue(matchVoteStatus.path("description").asString().contains("잔여 초"));
		assertEquals(Set.of("200", "400", "401", "403", "404", "500"), matchVoteStatus.path("responses").propertyNames());
		assertEquals("no-store", matchVoteStatus.at("/responses/200/headers/Cache-Control/schema/example").asString());
		assertEquals("#/components/schemas/MatchVoteStatusResponse",
				matchVoteStatus.at("/responses/200/content/application~1json/schema/$ref").asString());
		assertEquals(Set.of("matchRequestId", "status", "myChoice", "canVote", "remainingSeconds", "groups"),
				document.at("/components/schemas/MatchVoteStatusResponse/properties").propertyNames());
		assertEquals("integer", document.at("/components/schemas/MatchVoteStatusResponse/properties/remainingSeconds/type").asString());
		assertTrue(strings(document.at("/components/schemas/MatchVoteStatusResponse/required")).contains("remainingSeconds"));
		JsonNode myChoiceEnum = document.at("/components/schemas/MatchVoteStatusResponse/properties/myChoice/enum");
		assertEquals(3, myChoiceEnum.size());
		assertTrue(myChoiceEnum.toString().contains("APPROVE"));
		assertTrue(myChoiceEnum.toString().contains("REJECT"));
		assertTrue(myChoiceEnum.toString().contains("null"));
		assertEquals(Set.of("string", "null"),
				strings(document.at("/components/schemas/MatchVoteStatusResponse/properties/myChoice/type")));
		for (String responseCode : Set.of("400", "401", "403", "404", "500")) {
			assertEquals("no-store", matchVoteStatus.at("/responses/" + responseCode + "/headers/Cache-Control/schema/example").asString());
		}
		assertEquals(Set.of("groupId", "groupName", "groupDescription", "eligibleVoterCount", "approveCount", "rejectCount", "pendingCount"),
				document.at("/components/schemas/MatchVoteGroupStatus/properties").propertyNames());
		JsonNode myMatchVotes = document.at("/paths/" + pointer("/api/v1/users/me/match-votes") + "/get");
		assertTrue(myMatchVotes.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("200", "400", "401", "500"), myMatchVotes.path("responses").propertyNames());
		assertEquals("no-store", myMatchVotes.at("/responses/200/headers/Cache-Control/schema/example").asString());
		assertEquals("#/components/schemas/MyMatchVotesResponse",
				myMatchVotes.at("/responses/200/content/application~1json/schema/$ref").asString());
		JsonNode chatRooms = document.at("/paths/" + pointer("/api/v1/chat-rooms") + "/get");
		JsonNode readPosition = document.at("/paths/" + pointer("/api/v1/chat-rooms/{roomId}/read-position") + "/put");
		assertTrue(readPosition.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("204", "400", "401", "404", "500"), readPosition.path("responses").propertyNames());
		assertTrue(chatRooms.at("/security/0").has("accessBearer"));
		JsonNode sendMessage = document.at("/paths/" + pointer("/api/v1/chat-rooms/{roomId}/messages") + "/post");
		JsonNode deleteMessage = document.at("/paths/" + pointer("/api/v1/chat-rooms/{roomId}/messages/{messageId}") + "/delete");
		assertTrue(deleteMessage.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("204", "400", "401", "403", "404", "409", "500"), deleteMessage.path("responses").propertyNames());
		JsonNode messageHistory = document.at("/paths/" + pointer("/api/v1/chat-rooms/{roomId}/messages") + "/get");
		JsonNode messageSync = document.at("/paths/" + pointer("/api/v1/chat-rooms/{roomId}/messages/sync") + "/get");
		assertTrue(messageSync.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("200", "400", "401", "404", "500"), messageSync.path("responses").propertyNames());
		assertTrue(messageHistory.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("200", "400", "401", "404", "500"), messageHistory.path("responses").propertyNames());
		assertTrue(strings(document.at("/components/schemas/ChatHistoryMessage/required")).contains("unreadParticipantCount"));
		assertTrue(sendMessage.at("/security/0").has("accessBearer"));
		assertEquals(Set.of("201", "400", "401", "404", "409", "500"), sendMessage.path("responses").propertyNames());
		assertEquals(Set.of("200", "401", "500"), chatRooms.path("responses").propertyNames());
		assertEquals("#/components/schemas/ChatRoomSummary",
				chatRooms.at("/responses/200/content/application~1json/schema/items/$ref").asString());
		assertTrue(strings(document.at("/components/schemas/ChatRoomSummary/required")).contains("roomType"));
		assertTrue(document.at("/components/schemas/ChatRoomSummary/properties/roomType/enum").toString().contains("OFFICIAL"));
		assertTrue(strings(document.at("/components/schemas/ChatRoomSummary/properties/groupId/type")).contains("null"));
		assertTrue(strings(document.at("/components/schemas/ChatRoomSummary/properties/matchRequestId/type")).contains("null"));
		assertTrue(strings(document.at("/components/schemas/ChatRoomSummary/required")).contains("unreadCount"));
		assertEquals("int64", document.at("/components/schemas/ChatRoomSummary/properties/unreadCount/format").asString());
		assertTrue(strings(document.at("/components/schemas/ChatRoomSummary/required")).contains("participantCount"));
		assertEquals("int64", document.at("/components/schemas/ChatRoomSummary/properties/participantCount/format").asString());
		assertTrue(strings(document.at("/components/schemas/ChatRoomSummary/required")).contains("participants"));
		assertEquals(Set.of("nickname", "profileImageKey"),
				document.at("/components/schemas/ChatRoomParticipant/properties").propertyNames());
		assertTrue(document.at("/components/schemas/ChatRoomSummary/properties").has("lastMessagePreview"));
		assertEquals("date-time", document.at("/components/schemas/ChatRoomSummary/properties/lastMessageAt/format").asString());
		assertEquals(Set.of("201", "400", "401", "403", "404", "500"),
				document.at("/paths/~1api~1v1~1groups~1{groupId}~1invitations/post/responses").propertyNames());
		assertEquals(Set.of("200", "404", "409", "410", "500"),
				document.at("/paths/~1api~1v1~1group-invitations~1{token}/get/responses").propertyNames());
		assertEquals(Set.of("201", "401", "403", "404", "409", "410", "500", "503"),
				document.at("/paths/~1api~1v1~1group-invitations~1{token}~1accept/post/responses").propertyNames());
		assertEquals("#/components/schemas/GroupInvitationIssueResponse", document.at(
				"/paths/~1api~1v1~1groups~1{groupId}~1invitations/post/responses/201/content/application~1json/schema/$ref").asString());
		assertEquals(Set.of("groupId", "groupName", "profileImageKey", "memberCount", "expiresAt"),
				document.at("/components/schemas/GroupInvitationPreviewResponse/properties").propertyNames());
		assertTrue(document.at("/paths/~1api~1v1~1group-invitations~1{token}/get/responses/409/description").asString().contains("GROUP_FULL"));
		assertTrue(document.at("/paths/~1api~1v1~1group-invitations~1{token}~1accept/post/responses/409/description")
				.asString().contains("GROUP_INVITATION_REISSUE_REQUIRED"));
		assertTrue(document.at("/paths/~1api~1v1~1groups~1{groupId}~1invitations/post/security/0").has("accessBearer"));
		assertFalse(document.at("/paths/~1api~1v1~1group-invitations~1{token}/get").has("security"));
		assertTrue(document.at("/paths/~1api~1v1~1group-invitations~1{token}~1accept/post/security/0").has("accessBearer"));
		assertEquals("no-store", document.at(
				"/paths/~1api~1v1~1group-invitations~1{token}/get/responses/200/headers/Cache-Control/schema/example").asString());
		assertEquals("no-store", document.at(
				"/paths/~1api~1v1~1group-invitations~1{token}/get/responses/404/headers/Cache-Control/schema/example").asString());
		assertEquals("no-referrer", document.at(
				"/paths/~1api~1v1~1group-invitations~1{token}/get/responses/409/headers/Referrer-Policy/schema/example").asString());
		assertEquals("#/components/schemas/GroupInvitationAcceptedResponse", document.at(
				"/paths/~1api~1v1~1group-invitations~1{token}~1accept/post/responses/201/content/application~1json/schema/$ref").asString());
		assertEquals(Set.of("200", "400", "401", "500", "501", "503"),
				document.at("/paths/" + pointer(LOGIN) + "/post/responses").propertyNames());
		assertEquals(Set.of("201", "401", "409", "500", "503"),
				document.at("/paths/" + pointer(IDENTITY) + "/post/responses").propertyNames());
		assertEquals("#/components/schemas/ErrorResponse", document.at("/paths/" + pointer(LOGIN)
				+ "/post/responses/401/content/application~1json/schema/$ref").asString());
		assertEquals("#/components/schemas/ErrorResponse", document.at("/paths/" + pointer(LOGIN)
				+ "/post/responses/500/content/application~1json/schema/$ref").asString());
		assertEquals(Set.of("code", "message"), document.at("/components/schemas/ErrorResponse/properties").propertyNames());
		assertEquals("Bearer", document.at("/paths/" + pointer(IDENTITY)
				+ "/post/responses/401/headers/WWW-Authenticate/schema/example").asString());
	}

	@Test
	void documentsSignupSecurityAndDtoValidationWithoutAuthorizationParameterDuplication() throws Exception {
		JsonNode document = document();
		assertEquals("http", document.at("/components/securitySchemes/signupBearer/type").asString());
		assertEquals("bearer", document.at("/components/securitySchemes/signupBearer/scheme").asString());
		assertFalse(document.has("security"));
		assertFalse(document.at("/paths/" + pointer(LOGIN) + "/post").has("security"));
		for (String path : Set.of(TERMS, IDENTITY, IDENTITY + "/{id}/confirm",
				"/api/v1/auth/signup/region-resolutions")) {
			JsonNode operation = document.at("/paths/" + pointer(path) + "/post");
			assertTrue(operation.path("security").get(0).has("signupBearer"));
			assertFalse(operation.path("parameters").toString().contains("Authorization"));
		}
		JsonNode request = document.at("/components/schemas/SocialLoginRequest");
		assertTrue(strings(request.path("required")).containsAll(Set.of("provider", "idToken")));
		assertEquals("GOOGLE", request.at("/properties/provider/example").asString());
		JsonNode consents = document.at("/components/schemas/SignupTermsRequest/properties/consents");
		assertEquals(2, consents.path("minItems").asInt());
		assertEquals(2, consents.path("maxItems").asInt());
		assertEquals("date-time", document.at("/components/schemas/IdentityVerificationStartResponse/properties/expiresAt/format").asString());
	}

	@Test
	void preservesInterfaceRequestBindingValidationAndSignupAuthentication() throws Exception {
		mvc.perform(post(LOGIN).contentType(MediaType.APPLICATION_JSON)
				.content("{\"provider\":\"GOOGLE\",\"idToken\":\" \"}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post(TERMS).contentType(MediaType.APPLICATION_JSON).content("{\"consents\":[]}"))
				.andExpect(status().isBadRequest());
		mvc.perform(post(IDENTITY))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("WWW-Authenticate", "Bearer"))
				.andExpect(jsonPath("$.code").value("INVALID_SIGNUP_TOKEN"));
		mvc.perform(post(IDENTITY + "/invalid-uuid/confirm"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void groupedDtoRecordsKeepExistingSchemaNames() throws Exception {
		JsonNode document = document();
		assertTrue(document.path("components").path("schemas").propertyNames().containsAll(Set.of(
				"SocialLoginRequest", "SignupRequiredResponse", "SignupTermsRequest", "Consent",
				"IdentityVerificationStartResponse", "IdentityVerificationConfirmResponse", "ErrorResponse")));
		assertEquals("#/components/schemas/SignupTermsResponse", document.at("/paths/" + pointer(TERMS)
				+ "/post/responses/200/content/application~1json/schema/$ref").asString());
	}

	@Test
	void documentsTermsCatalogSeparatelyFromSignupAuthentication() throws Exception {
		JsonNode document = document();
		JsonNode operation = document.at("/paths/~1api~1v1~1terms/get");
		assertFalse(operation.has("security"));
		assertEquals("약관", operation.path("tags").get(0).asString());
		assertEquals(Set.of("200", "500", "503"), operation.path("responses").propertyNames());
		assertEquals("#/components/schemas/TermsCatalogResponse",
				operation.at("/responses/200/content/application~1json/schema/$ref").asString());
		assertEquals(Set.of("draft", "terms"),
				document.at("/components/schemas/TermsCatalogResponse/properties").propertyNames());
		assertEquals(Set.of("draft", "terms"),
				strings(document.at("/components/schemas/TermsCatalogResponse/required")));
		assertEquals(Set.of("id", "version", "required", "title", "body"),
				strings(document.at("/components/schemas/TermsItemResponse/required")));
	}

	@Test
	void servesSwaggerUiAndDisablesTokenPersistenceAndExternalValidation() throws Exception {
		mvc.perform(get("/swagger-ui/index.html"))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML));
		mvc.perform(get("/v3/api-docs/swagger-config"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.persistAuthorization").value(false))
				.andExpect(jsonPath("$.validatorUrl").value("none"));
	}


	@Test
	void documentsGroupSecurityRetryHeaderAndActualErrorStatuses() throws Exception {
		JsonNode document = document();
		JsonNode operation = document.at("/paths/~1api~1v1~1groups/post");
		assertTrue(operation.path("security").get(0).has("accessBearer"));
		assertEquals(Set.of("201", "400", "401", "403", "409", "500", "503"), operation.path("responses").propertyNames());
		assertEquals("Bearer", operation.at("/responses/401/headers/WWW-Authenticate/schema/example").asString());
		assertEquals("no-store", operation.at("/responses/201/headers/Cache-Control/schema/example").asString());
		assertEquals(1, operation.path("parameters").size());
		assertEquals("Idempotency-Key", operation.path("parameters").get(0).path("name").asString());
		assertTrue(operation.path("parameters").get(0).path("required").asBoolean());
		assertEquals(Set.of("id", "createdAt"), document.at("/components/schemas/CreatedGroupResponse/properties").propertyNames());
	}

	@Test
	void documentsGroupDetailSecurityPrivacyAndCachePolicy() throws Exception {
		JsonNode document = document();
		JsonNode operation = document.at("/paths/" + pointer("/api/v1/groups/{groupId}") + "/get");
		assertTrue(operation.path("security").get(0).has("accessBearer"));
		assertEquals(Set.of("200", "400", "401", "404", "500"), operation.path("responses").propertyNames());
		assertEquals("no-store", operation.at("/responses/200/headers/Cache-Control/schema/example").asString());
		assertEquals(Set.of("id", "name", "profileImageKey", "description", "region", "interests", "members", "memberCount", "isFavorite"),
				document.at("/components/schemas/GroupDetailResponse/properties").propertyNames());
		assertEquals(Set.of("nickname", "profileImageKey"),
				document.at("/components/schemas/GroupMemberDetailResponse/properties").propertyNames());
	}

	@Test
	void documentsNullableGroupFieldsAsPresentAndAllowsNull() throws Exception {
		JsonNode schema = document().at("/components/schemas/GroupDetailResponse");
		assertEquals(Set.of("id", "name", "profileImageKey", "description", "region", "interests", "members", "memberCount", "isFavorite"),
				strings(schema.path("required")));
		assertEquals(Set.of("string", "null"), strings(schema.at("/properties/profileImageKey/type")));
		assertEquals(Set.of("string", "null"), strings(schema.at("/properties/description/type")));
	}

	private JsonNode document() throws Exception {
		String body = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		return JsonMapper.shared().readTree(body);
	}

	private Set<String> strings(JsonNode array) {
		return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asString).collect(Collectors.toSet());
	}

	private String pointer(String path) {
		return path.replace("/", "~1");
	}
}
