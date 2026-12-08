package com.securityauditor.repository.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.securityauditor.repository.entity.GitRepository;

public interface GitRepositoryRepository
        extends JpaRepository<GitRepository, Long> {

    Optional<GitRepository> findByIdAndUser_Email(
            Long id,
            String email);

    List<GitRepository> findAllByUser_EmailOrderByCreatedAtDesc(
            String email);

    Optional<GitRepository> findFirstByOwnerAndNameOrderByCreatedAtAsc(
            String owner,
            String name);
}