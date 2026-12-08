
package com.securityauditor.finding;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FindingRepository extends JpaRepository<Finding, Long> {

    List<Finding> findByScanId(Long scanId);

    @Modifying
    @Query("DELETE FROM Finding f WHERE f.scan.id = :scanId")
    int deleteFindingsByScanId(@Param("scanId") Long scanId);
}
