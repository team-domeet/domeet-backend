package com.domeet.backend.domain.chat.service;

import com.domeet.backend.domain.chat.entity.GroupChatRoom;
import com.domeet.backend.domain.chat.repository.GroupChatMemberRepository;
import com.domeet.backend.domain.chat.repository.ChatMessageImageRepository;
import com.domeet.backend.domain.matching.entity.MatchRequest;
import com.domeet.backend.domain.notification.service.NotificationService;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OfficialChatClosureService {
	private final GroupChatMemberRepository participants;
	private final NotificationService notifications;
	private final ChatMessageImageRepository images;

	public OfficialChatClosureService(GroupChatMemberRepository participants, NotificationService notifications,
			ChatMessageImageRepository images) {
		this.participants = participants;
		this.notifications = notifications;
		this.images = images;
	}

	@Transactional(propagation = Propagation.MANDATORY)
	public void close(GroupChatRoom room, MatchRequest match, Instant closedAt) {
		// Capture recipients under the match lock before recording the final departure.
		var recipients = participants.findCurrentParticipantIds(room.getId());
		room.close(closedAt);
		match.end(closedAt);
		images.deleteForRoom(room.getId());
		notifications.recordChatClosure(match.getId(), recipients, closedAt);
	}
}
