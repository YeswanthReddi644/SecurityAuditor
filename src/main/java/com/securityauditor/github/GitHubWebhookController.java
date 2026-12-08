
package com.securityauditor.github;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.securityauditor.scan.entity.Scan;
import com.securityauditor.scan.service.ScanService;

import jakarta.annotation.PostConstruct;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/v1/github/webhook")
public class GitHubWebhookController {

    @Value("${github.webhook.secret}")
    private String webhookSecret;

    private final GitHubApiService githubApiService;
    private final ScanService scanService;
    private final ObjectMapper mapper;

    public GitHubWebhookController(
            GitHubApiService githubApiService,
            ScanService scanService,
            ObjectMapper mapper) {

        this.githubApiService = githubApiService;
        this.scanService = scanService;
        this.mapper = mapper;
    }

    @PostConstruct
    public void checkWebhookSecret() {
        System.out.println("Webhook secret loaded: "
                + (webhookSecret != null && !webhookSecret.isBlank()));

        System.out.println("Webhook secret length: "
                + (webhookSecret == null ? 0 : webhookSecret.length()));
    }

    @PostMapping
    public ResponseEntity<String> receiveWebhook(
            @RequestHeader(value = "X-GitHub-Event", required = false)
            String event,

            @RequestHeader(value = "X-GitHub-Delivery", required = false)
            String deliveryId,

            @RequestHeader(value = "X-Hub-Signature-256", required = false)
            String signature,

            @RequestBody String payload) {

        // Step 1: Validate GitHub signature
        if (!isValidSignature(payload, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body("Invalid webhook signature");
        }

        System.out.println("GitHub event received: " + event);
        System.out.println("Delivery ID: " + deliveryId);

        // Step 2: Handle GitHub ping event
        if ("ping".equals(event)) {
            return ResponseEntity.ok(
                    "Webhook connected successfully");
        }

     // Step 3: Handle GitHub Actions workflow completion
     if ("workflow_run".equals(event)) {
         try {
             JsonNode json = mapper.readTree(payload);

             String action = json.path("action").asText();

             // Process only completed workflows
             if (!"completed".equals(action)) {
                 return ResponseEntity.ok(
                         "Workflow action ignored: " + action);
             }

             JsonNode workflowRun = json.path("workflow_run");

             String displayTitle = workflowRun
                     .path("display_title").asText();

             String conclusion = workflowRun
                     .path("conclusion").asText();

             System.out.println("Workflow completed: " + displayTitle);
             System.out.println("Workflow conclusion: " + conclusion);

             // Process only successful Semgrep scans
          // Handle failed Semgrep workflows
             if (!"success".equals(conclusion)) {

                 System.out.println(
                         "Semgrep workflow failed for: " + displayTitle);

                 String prefix = "Security Auditor Scan ID ";

                 if (displayTitle.startsWith(prefix)) {

                     String scanIdText = displayTitle.substring(prefix.length());

                     if (scanIdText.matches("\\d+")) {

                         Long scanId = Long.parseLong(scanIdText);

                         scanService.markScanAsFailed(scanId);
                     }
                 }

                 return ResponseEntity.ok(
                         "Workflow failed. Scan marked as FAILED.");
             }

             String prefix = "Security Auditor Scan ID ";

             if (!displayTitle.startsWith(prefix)) {
                 return ResponseEntity.ok(
                         "Unrelated workflow ignored.");
             }

             String scanIdText = displayTitle.substring(prefix.length());

             if (!scanIdText.matches("\\d+")) {
                 return ResponseEntity.badRequest()
                         .body("Invalid scan ID in workflow title");
             }

             Long scanId = Long.parseLong(scanIdText);

             System.out.println(
                     "Processing completed scan ID: " + scanId);

             // Download report, save findings and update scan status
             int findingsSaved = scanService.processCompletedScan(scanId);

             System.out.println(
                     "Semgrep findings saved: " + findingsSaved);

             return ResponseEntity.ok(
                     "Scan completed successfully. Scan ID: "
                             + scanId + ", Findings saved: " + findingsSaved);

         } catch (Exception e) {
             e.printStackTrace();

             return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                     .body("Failed to process completed workflow: "
                             + e.getMessage());
         }
     }


        // Step 3: Handle pull request event
        if ("pull_request".equals(event)) {

            try {
                JsonNode json = mapper.readTree(payload);

                String action = json.path("action").asText();

                if (!action.equals("opened")
                        && !action.equals("synchronize")
                        && !action.equals("reopened")) {

                    return ResponseEntity.ok(
                            "Pull request action ignored: " + action);
                }

                int prNumber = json.path("number").asInt();

                String fullRepoName = json.path("repository")
                        .path("full_name").asText();

                String headSha = json.path("pull_request")
                        .path("head").path("sha").asText();

                String baseSha = json.path("pull_request")
                        .path("base").path("sha").asText();

                if (prNumber <= 0 || fullRepoName.isBlank()
                        || headSha.isBlank() || baseSha.isBlank()) {

                    return ResponseEntity.badRequest()
                            .body("Missing required pull request details");
                }

                String[] repoParts = fullRepoName.split("/", 2);

                if (repoParts.length != 2) {
                    return ResponseEntity.badRequest()
                            .body("Invalid repository name");
                }

                String owner = repoParts[0];
                String repoName = repoParts[1];

                System.out.println("PR Action: " + action);
                System.out.println("Repository: " + fullRepoName);
                System.out.println("PR Number: " + prNumber);
                System.out.println("Head SHA: " + headSha);
                System.out.println("Base SHA: " + baseSha);

                // Step 4: Create a database scan record
                Scan scan = scanService.createPullRequestScan(
                        owner,
                        repoName,
                        headSha,
                        prNumber
                );

                // Step 5: Get the actual PostgreSQL scan ID
                Long scanId = scan.getId();

                System.out.println(
                        "Database scan created. Scan ID: " + scanId);

                // Step 6: Trigger GitHub Actions
                githubApiService.triggerPullRequestSemgrepWorkflow(
                        owner,
                        repoName,
                        scanId,
                        prNumber,
                        headSha,
                        baseSha
                );

                System.out.println(
                        "Semgrep PR scan triggered successfully!");

                return ResponseEntity.ok(
                        "PR scan triggered successfully. "
                                + "Database Scan ID: " + scanId);

            } catch (Exception e) {

                e.printStackTrace();

                return ResponseEntity.status(
                        HttpStatus.INTERNAL_SERVER_ERROR)
                        .body("Failed to process pull request: "
                                + e.getMessage());
            }
        }

        return ResponseEntity.ok("Event ignored");
    }

    private boolean isValidSignature(
            String payload,
            String signature) {

        if (webhookSecret == null || webhookSecret.isBlank()
                || signature == null
                || !signature.startsWith("sha256=")) {
            return false;
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");

            SecretKeySpec key = new SecretKeySpec(
                    webhookSecret.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256");

            mac.init(key);

            byte[] calculatedHash = mac.doFinal(
                    payload.getBytes(StandardCharsets.UTF_8));

            String expectedSignature =
                    "sha256=" + HexFormat.of().formatHex(calculatedHash);

            return MessageDigest.isEqual(
                    expectedSignature.getBytes(StandardCharsets.UTF_8),
                    signature.getBytes(StandardCharsets.UTF_8));

        } catch (Exception e) {
            return false;
        }
    }
}
