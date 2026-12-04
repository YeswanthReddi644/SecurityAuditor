
package com.securityauditor.scan.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.securityauditor.scan.dto.CreateScanRequest;
import com.securityauditor.scan.dto.ScanResponse;
import com.securityauditor.scan.service.ScanService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/scans")
public class ScanController {

    private final ScanService scanService;

    public ScanController(ScanService scanService) {
        this.scanService = scanService;
    }

    // Create a new scan
    @PostMapping
    public ResponseEntity<ScanResponse> createScan(
            @Valid @RequestBody CreateScanRequest request,
            Authentication authentication) {

        String userEmail = authentication.getName();

        ScanResponse response =
                scanService.createScan(request, userEmail);

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    // Check scan status
    @GetMapping("/{scanId}")
    public ResponseEntity<ScanResponse> getScanStatus(
            @PathVariable Long scanId) {

        try {
            ScanResponse response =
                    scanService.getScanStatus(scanId);

            return ResponseEntity.ok(response);

        } catch (IllegalArgumentException e) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    e.getMessage());

        } catch (Exception e) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to check scan status.");
        }
    }

    // Process a completed scan manually
    @GetMapping("/{scanId}/process")
    public ResponseEntity<String> processScan(
            @PathVariable Long scanId) {

        try {
            int findingsCount =
                    scanService.processCompletedScan(scanId);

            return ResponseEntity.ok(
                    "Scan processed successfully.\n"
                    + "Scan ID: " + scanId + "\n"
                    + "Findings saved: " + findingsCount
            );

        } catch (IllegalStateException e) {

            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    e.getMessage());

        } catch (IllegalArgumentException e) {

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    e.getMessage());

        } catch (Exception e) {

            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to process scan.");
        }
    }

    // --------------------------------------------------
    // GET SCAN HISTORY
    // --------------------------------------------------

    @GetMapping("/history/{repositoryId}")
    public ResponseEntity<?> getScanHistory(
            @PathVariable Long repositoryId,
            Authentication authentication) {

        try {
            String userEmail = authentication.getName();

            // Verify that this repository belongs to the logged-in user
            boolean repositoryExists =
                    scanService.repositoryBelongsToUser(
                            repositoryId,
                            userEmail
                    );

            if (!repositoryExists) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Repository not found"
                );
            }

            return ResponseEntity.ok(
                    scanService.getScanHistory(repositoryId)
            );

        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "Failed to retrieve scan history"
            );
        }
    }

    
}
