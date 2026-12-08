package com.domeet.backend.domain.chat.repository;

import com.domeet.backend.domain.chat.entity.ChatReadPosition;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChatReadPositionRepository extends JpaRepository<ChatReadPosition, Long> {
}
