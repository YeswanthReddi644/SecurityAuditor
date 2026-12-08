
package com.securityauditor.scan.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.securityauditor.scan.entity.Scan;
import com.securityauditor.scan.entity.ScanStatus;

import jakarta.persistence.LockModeType;

public interface ScanRepository extends JpaRepository<Scan, Long> {

    // Find an existing scan for the same repository version
    Optional<Scan> findFirstByRepository_IdAndCommitShaAndStatusIn(
            Long repositoryId,
            String commitSha,
            List<ScanStatus> statuses
    );
    @Query("""
    	    SELECT COUNT(s) > 0
    	    FROM Scan s
    	    WHERE s.id = :scanId
    	    AND s.repository.user.email = :email
    	    """)
    	boolean existsByIdAndUserEmail(
    	        @Param("scanId") Long scanId,
    	        @Param("email") String email);

    // Get all scans for a repository, newest first
    List<Scan> findByRepository_IdOrderByCreatedAtDesc(
            Long repositoryId
    );
    // Lock a scan row while processing to prevent concurrent duplicate scans
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Scan s WHERE s.id = :scanId")
    Optional<Scan> findByIdForUpdate(@Param("scanId") Long scanId);
}
