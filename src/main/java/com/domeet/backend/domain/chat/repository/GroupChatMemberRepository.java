package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.GroupChatMember;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupChatMemberRepository extends JpaRepository<GroupChatMember, Long> {
}
