package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.GroupChatMember;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupChatMemberRepository extends JpaRepository<GroupChatMember, Long> {
	Optional<GroupChatMember> findByChatRoomIdAndUserIdAndLeftAtIsNull(long chatRoomId, long userId);
}
