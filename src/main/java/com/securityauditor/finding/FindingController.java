
package com.securityauditor.finding;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.securityauditor.finding.dto.FindingResponse;

@RestController
@RequestMapping("/api/v1/scans")
public class FindingController {

    private final FindingService findingService;

    public FindingController(FindingService findingService) {
        this.findingService = findingService;
    }

    @GetMapping("/{scanId}/findings")
    public ResponseEntity<List<FindingResponse>> getFindings(
            @PathVariable Long scanId,
            Authentication authentication) {

        String email = authentication.getName();

        boolean belongsToUser =
                findingService.scanBelongsToUser(scanId, email);

        if (!belongsToUser) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Scan not found"
            );
        }

        List<FindingResponse> findings =
                findingService.getFindingsByScanId(scanId);

        return ResponseEntity.ok(findings);
    }
}
