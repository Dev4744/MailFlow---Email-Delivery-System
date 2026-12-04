package com.mailow.api;

import com.mailow.model.AttemptStatus;
import com.mailow.model.EmailAttempt;

import java.time.Instant;
import java.util.UUID;

public record AttemptResponse(
        UUID id,
        UUID emailId,
        int attemptNumber,
        AttemptStatus status,
        Instant startedAt,
        Instant completedAt,
        String smtpResponse,
        String errorMessage) {

    public static AttemptResponse from(EmailAttempt attempt) {
        return new AttemptResponse(attempt.id(), attempt.emailId(), attempt.attemptNumber(), attempt.status(),
                attempt.startedAt(), attempt.completedAt(), attempt.smtpResponse(), attempt.errorMessage());
    }
}
