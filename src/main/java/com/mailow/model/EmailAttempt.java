package com.mailow.model;

import java.time.Instant;
import java.util.UUID;

public record EmailAttempt(
        UUID id,
        UUID emailId,
        int attemptNumber,
        AttemptStatus status,
        Instant startedAt,
        Instant completedAt,
        String smtpResponse,
        String errorMessage) {
}
