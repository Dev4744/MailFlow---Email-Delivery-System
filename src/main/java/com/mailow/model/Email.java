package com.mailow.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record Email(
        UUID id,
        String sender,
        List<String> recipients,
        List<String> cc,
        List<String> bcc,
        String subject,
        String body,
        ContentType contentType,
        EmailStatus status,
        int attempts,
        int maxAttempts,
        Instant nextAttemptAt,
        String lastError,
        Instant createdAt,
        Instant updatedAt) {
}
