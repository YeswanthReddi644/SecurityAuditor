
package com.securityauditor.user.repository;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.securityauditor.user.entity.User;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByEmailAndIdNot(String email, Long id);
}
