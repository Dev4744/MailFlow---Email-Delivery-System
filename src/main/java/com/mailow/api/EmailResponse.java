package com.mailow.api;

import com.mailow.model.ContentType;
import com.mailow.model.Email;
import com.mailow.model.EmailStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Public view of an email. bcc and body are intentionally left out; no SMTP credentials exist here. */
public record EmailResponse(
        UUID id,
        String from,
        List<String> to,
        List<String> cc,
        String subject,
        ContentType contentType,
        EmailStatus status,
        int attempts,
        int maxAttempts,
        Instant nextAttemptAt,
        String lastError,
        Instant createdAt,
        Instant updatedAt) {

    public static EmailResponse from(Email email) {
        return new EmailResponse(email.id(), email.sender(), email.recipients(), email.cc(),
                email.subject(), email.contentType(), email.status(), email.attempts(), email.maxAttempts(),
                email.nextAttemptAt(), email.lastError(), email.createdAt(), email.updatedAt());
    }
}
