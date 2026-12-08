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

import jakarta.transaction.Transactional;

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

    @Transactional
    public int processCompletedScan(Long scanId) throws Exception {
    	Scan scan = scanRepository.findByIdForUpdate(scanId)
    	        .orElseThrow(() ->
    	                new RuntimeException("Scan not found: " + scanId));

        if (scan.getStatus() == ScanStatus.COMPLETED) {
            System.out.println(
                    "Scan " + scanId + " is already completed. Skipping duplicate processing.");

            return 0;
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
     // Post security findings to GitHub PR if this is a PR scan.
        if (scan.getPrNumber() != null && scan.getPrNumber() > 0) {

            String prReport = buildPullRequestReport(
                    scan.getId(),
                    scan.getCommitSha(),
                    findings
            );

            gitHubApiService.createPullRequestComment(
                    repository.getOwner(),
                    repository.getName(),
                    scan.getPrNumber(),
                    prReport
            );

            System.out.println(
                    "Security report posted to PR #"
                            + scan.getPrNumber()
            );
        }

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

public Scan createPullRequestScan(
        String owner,
        String repoName,
        String headSha,
        Integer prNumber) {

    GitRepository repository =
            gitRepositoryRepository
                    .findFirstByOwnerAndNameOrderByCreatedAtAsc(
                            owner,
                            repoName)
                    .orElseThrow(() ->
                            new RuntimeException(
                                    "Repository not found: "
                                            + owner + "/" + repoName));

    Scan scan = new Scan(
            ScanStatus.QUEUED,
            LocalDateTime.now(),
            repository
    );

    scan.setCommitSha(headSha);
    scan.setPrNumber(prNumber);

    return scanRepository.save(scan);
}
    @Transactional
    public void markScanAsFailed(Long scanId) {

        Scan scan = scanRepository.findByIdForUpdate(scanId)
                .orElseThrow(() ->
                        new RuntimeException("Scan not found: " + scanId));

        if (scan.getStatus() == ScanStatus.COMPLETED
                || scan.getStatus() == ScanStatus.FAILED) {

            System.out.println(
                    "Scan " + scanId + " is already finalized. Skipping.");

            return;
        }

        scan.setStatus(ScanStatus.FAILED);

        scanRepository.save(scan);

        System.out.println(
                "Scan " + scanId + " marked as FAILED.");
    }
    private String buildPullRequestReport(
            Long scanId,
            String commitSha,
            List<Finding> findings) {

        StringBuilder report = new StringBuilder();

        report.append("## 🔐 Security Auditor Scan Results\n\n");

        report.append("**Scan ID:** ").append(scanId).append("\n");
        report.append("**Commit:** `").append(commitSha).append("`\n");
        report.append("**Total Findings:** ").append(findings.size()).append("\n\n");

        if (findings.isEmpty()) {
            report.append("### ✅ No vulnerabilities detected!\n\n");
            report.append("Semgrep did not identify any security findings.");
            return report.toString();
        }

        report.append("### Vulnerability Details\n\n");

        for (int i = 0; i < findings.size(); i++) {

            Finding finding = findings.get(i);

            report.append("### ")
                  .append(i + 1)
                  .append(". ")
                  .append(finding.getSeverity())
                  .append(" - ")
                  .append(finding.getRuleId())
                  .append("\n\n");

            report.append("**File:** `")
                  .append(finding.getFilePath())
                  .append("`\n\n");

            report.append("**Lines:** ")
                  .append(finding.getStartLine())
                  .append(" - ")
                  .append(finding.getEndLine())
                  .append("\n\n");

            report.append("**Category:** ")
                  .append(finding.getCategory())
                  .append("\n\n");

            report.append("**CWE:** ")
                  .append(finding.getCwe())
                  .append("\n\n");

            report.append("**Description:** ")
                  .append(finding.getMessage())
                  .append("\n\n");

            if (finding.getAiExplanation() != null
                    && !finding.getAiExplanation().isBlank()) {

                report.append("**AI Security Analysis:**\n\n");

                report.append(finding.getAiExplanation())
                      .append("\n\n");
            }

            report.append("---\n\n");
        }

        report.append("*Generated automatically by Security Auditor.*");

        return report.toString();
    }

}