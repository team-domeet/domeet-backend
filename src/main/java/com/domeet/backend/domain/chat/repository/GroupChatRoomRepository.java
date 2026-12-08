package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.GroupChatRoom;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupChatRoomRepository extends JpaRepository<GroupChatRoom, Long> {
}
