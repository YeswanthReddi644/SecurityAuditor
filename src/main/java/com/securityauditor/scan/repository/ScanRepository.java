
package com.securityauditor.scan.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.securityauditor.scan.entity.Scan;
import com.securityauditor.scan.entity.ScanStatus;

public interface ScanRepository extends JpaRepository<Scan, Long> {

    // Find an existing scan for the same repository version
    Optional<Scan> findFirstByRepository_IdAndCommitShaAndStatusIn(
            Long repositoryId,
            String commitSha,
            List<ScanStatus> statuses
    );

    // Get all scans for a repository, newest first
    List<Scan> findByRepository_IdOrderByCreatedAtDesc(
            Long repositoryId
    );
}
