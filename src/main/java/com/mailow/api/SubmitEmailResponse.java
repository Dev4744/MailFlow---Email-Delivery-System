package com.mailow.api;

import com.mailow.model.Email;
import com.mailow.model.EmailStatus;

import java.time.Instant;
import java.util.UUID;

public record SubmitEmailResponse(UUID id, EmailStatus status, Instant createdAt) {

    public static SubmitEmailResponse from(Email email) {
        return new SubmitEmailResponse(email.id(), email.status(), email.createdAt());
    }
}
