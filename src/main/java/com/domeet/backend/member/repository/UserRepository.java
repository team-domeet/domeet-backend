package com.domeet.backend.member.repository;

import com.domeet.backend.member.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
}
