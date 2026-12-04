package com.securityauditor.scan.service;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.stereotype.Service;

import com.securityauditor.finding.Finding;
import com.securityauditor.finding.FindingService;
import com.securityauditor.github.GitHubApiService;
import com.securityauditor.repository.entity.GitRepository;
import com.securityauditor.repository.repository.GitRepositoryRepository;
import com.securityauditor.scan.dto.CreateScanRequest;
import com.securityauditor.scan.dto.ScanResponse;
import com.securityauditor.scan.entity.Scan;
import com.securityauditor.scan.entity.ScanStatus;
import com.securityauditor.scan.repository.ScanRepository;

@Service
public class ScanService {

    private final FindingService findingService;
    private final ScanRepository scanRepository;
    private final GitRepositoryRepository gitRepositoryRepository;
    private final GitHubApiService gitHubApiService;

    public ScanService(
            ScanRepository scanRepository,
            GitRepositoryRepository gitRepositoryRepository,
            GitHubApiService gitHubApiService,
            FindingService findingService) {

        this.scanRepository = scanRepository;
        this.gitRepositoryRepository = gitRepositoryRepository;
        this.gitHubApiService = gitHubApiService;
        this.findingService = findingService;
    }

    // --------------------------------------------------
    // CREATE SCAN
    // --------------------------------------------------

    public ScanResponse createScan(
            CreateScanRequest request,
            String userEmail) {

        // Step 1: Find the repository belonging to the user.
        GitRepository repository =
                gitRepositoryRepository
                        .findByIdAndUser_Email(
                                request.getRepositoryId(),
                                userEmail)
                        .orElseThrow(() ->
                                new RuntimeException("Repository not found"));

        try {

            // Step 2: Get the latest commit SHA from GitHub.
            String latestCommitSha =
                    gitHubApiService.getLatestCommitSha(
                            repository.getOwner(),
                            repository.getName());

            // Step 3: Check whether a scan already exists
            // for this repository and commit SHA.
            var existingScan =
                    scanRepository
                            .findFirstByRepository_IdAndCommitShaAndStatusIn(
                                    repository.getId(),
                                    latestCommitSha,
                                    List.of(
                                            ScanStatus.QUEUED,
                                            ScanStatus.RUNNING,
                                            ScanStatus.COMPLETED
                                    )
                            );

            // Step 4: If a scan already exists,
            // return it instead of creating another.
            if (existingScan.isPresent()) {

                Scan savedScan = existingScan.get();

                return new ScanResponse(
                        savedScan.getId(),
                        savedScan.getStatus(),
                        savedScan.getCreatedAt(),
                        savedScan.getStartedAt(),
                        savedScan.getCompletedAt(),
                        savedScan.getRepository().getId(),
                        savedScan.getRepository().getName()
                );
            }

            // Step 5: Create a new scan if no matching scan exists.
            Scan scan = new Scan(
                    ScanStatus.QUEUED,
                    LocalDateTime.now(),
                    repository
            );

            // Store the commit SHA.
            scan.setCommitSha(latestCommitSha);

            Scan savedScan = scanRepository.save(scan);

            // Step 6: Trigger the Semgrep workflow.
            gitHubApiService.triggerSemgrepWorkflow(
                    repository.getOwner(),
                    repository.getName(),
                    savedScan.getId()
            );

            // Step 7: Update scan status.
            savedScan.setStatus(ScanStatus.RUNNING);
            savedScan.setStartedAt(LocalDateTime.now());

            savedScan = scanRepository.save(savedScan);

            // Step 8: Return the new scan response.
            return new ScanResponse(
                    savedScan.getId(),
                    savedScan.getStatus(),
                    savedScan.getCreatedAt(),
                    savedScan.getStartedAt(),
                    savedScan.getCompletedAt(),
                    savedScan.getRepository().getId(),
                    savedScan.getRepository().getName()
            );

        } catch (Exception e) {

            throw new RuntimeException(
                    "Failed to create or retrieve scan: "
                            + e.getMessage(),
                    e
            );
        }
    }

    // --------------------------------------------------
    // PROCESS COMPLETED SCAN
    // --------------------------------------------------

    public int processCompletedScan(Long scanId) throws Exception {

        Scan scan = scanRepository.findById(scanId)
                .orElseThrow(() ->
                        new RuntimeException("Scan not found: " + scanId));

        if (scan.getStatus() == ScanStatus.COMPLETED) {
            throw new IllegalStateException(
                    "Scan " + scanId + " is already completed.");
        }

        GitRepository repository = scan.getRepository();

        long runId = gitHubApiService.findSemgrepWorkflowRun(
                repository.getOwner(),
                repository.getName(),
                scanId
        );

        String report = gitHubApiService.downloadSemgrepReport(
                repository.getOwner(),
                repository.getName(),
                runId
        );

        List<Finding> findings =
                findingService.saveSemgrepResults(scanId, report);

        scan.setStatus(ScanStatus.COMPLETED);
        scan.setCompletedAt(LocalDateTime.now());

        scanRepository.save(scan);

        return findings.size();
    }

    // --------------------------------------------------
    // GET SCAN STATUS
    // --------------------------------------------------

    public ScanResponse getScanStatus(Long scanId) throws Exception {

        Scan scan = scanRepository.findById(scanId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Scan not found: " + scanId));

        if (scan.getStatus() == ScanStatus.RUNNING) {

            try {
                processCompletedScan(scanId);
            } catch (IllegalStateException e) {
                // Workflow may still be running.
            }
        }

        Scan updatedScan = scanRepository.findById(scanId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Scan not found: " + scanId));

        return new ScanResponse(
                updatedScan.getId(),
                updatedScan.getStatus(),
                updatedScan.getCreatedAt(),
                updatedScan.getStartedAt(),
                updatedScan.getCompletedAt(),
                updatedScan.getRepository().getId(),
                updatedScan.getRepository().getName()
        );
    }

    // --------------------------------------------------
    // GET SCAN HISTORY
    // --------------------------------------------------

    public List<Scan> getScanHistory(Long repositoryId) {

        return scanRepository
                .findByRepository_IdOrderByCreatedAtDesc(repositoryId);
    }

    // --------------------------------------------------
    // VERIFY REPOSITORY OWNERSHIP
    // --------------------------------------------------

    public boolean repositoryBelongsToUser(
            Long repositoryId,
            String userEmail) {

        return gitRepositoryRepository
                .findByIdAndUser_Email(repositoryId, userEmail)
                .isPresent();
    }


}