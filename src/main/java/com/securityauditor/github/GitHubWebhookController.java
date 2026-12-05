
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

@RestController
@RequestMapping("/api/v1/github/webhook")
public class GitHubWebhookController {

    @Value("${github.webhook.secret}")
    private String webhookSecret;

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

        // Step 3: Handle pull request event
        if ("pull_request".equals(event)) {
            return ResponseEntity.ok(
                    "Pull request event received successfully");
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
