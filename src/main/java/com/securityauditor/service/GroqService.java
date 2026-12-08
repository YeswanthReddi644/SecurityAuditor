
package com.securityauditor.service;

import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Service
public class GroqService {

    @Value("${groq.api.key}")
    private String apiKey;

    private final RestClient restClient =
            RestClient.builder()
                    .baseUrl("https://api.groq.com/openai/v1")
                    .build();

    private static final int MAX_RETRIES = 2;
    private static final long DEFAULT_WAIT_SECONDS = 10;

    public String generateExplanation(String prompt) {

        Map<String, Object> requestBody = Map.of(
                "model", "openai/gpt-oss-120b",
                "messages", List.of(
                        Map.of(
                                "role", "user",
                                "content", prompt
                        )
                )
        );

        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {

            try {
                Map response = restClient.post()
                        .uri("/chat/completions")
                        .header("Authorization", "Bearer " + apiKey)
                        .header("Content-Type", "application/json")
                        .body(requestBody)
                        .retrieve()
                        .body(Map.class);

                if (response == null) {
                    throw new IllegalStateException(
                            "Empty response received from Groq");
                }

                List choices = (List) response.get("choices");

                if (choices == null || choices.isEmpty()) {
                    throw new IllegalStateException(
                            "Groq response does not contain choices");
                }

                Map firstChoice = (Map) choices.get(0);
                Map message = (Map) firstChoice.get("message");

                return (String) message.get("content");

            } catch (HttpClientErrorException.TooManyRequests ex) {

                if (attempt == MAX_RETRIES) {
                    System.err.println(
                            "Groq rate limit exceeded. Maximum retries reached.");
                    throw ex;
                }

                long waitSeconds = getRetryWaitSeconds(ex);

                System.out.println(
                        "Groq rate limit reached. Retrying in "
                                + waitSeconds + " seconds. Attempt "
                                + (attempt + 1) + " of " + MAX_RETRIES);

                try {
                    Thread.sleep(waitSeconds * 1000);
                } catch (InterruptedException interruptedException) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(
                            "Groq retry interrupted",
                            interruptedException);
                }
            }
        }

        throw new IllegalStateException(
                "Unable to generate Groq explanation");
    }

    private long getRetryWaitSeconds(
            HttpClientErrorException.TooManyRequests ex) {

        String retryAfter = ex.getResponseHeaders() != null
                ? ex.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER)
                : null;

        if (retryAfter != null) {
            try {
                long seconds = Long.parseLong(retryAfter);
                return Math.max(1, Math.min(seconds, 30));
            } catch (NumberFormatException ignored) {
                // Use the default wait if the header is not numeric.
            }
        }

        return DEFAULT_WAIT_SECONDS;
    }
}
