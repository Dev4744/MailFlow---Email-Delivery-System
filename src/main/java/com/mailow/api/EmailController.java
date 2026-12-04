package com.mailow.api;

import com.mailow.model.Email;
import com.mailow.model.EmailStatus;
import com.mailow.service.EmailService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/emails")
public class EmailController {

    private static final int MAX_PAGE_SIZE = 100;

    private final EmailService emailService;

    public EmailController(EmailService emailService) {
        this.emailService = emailService;
    }

    /** 202 Accepted: the email is stored and queued, delivery happens later. */
    @PostMapping
    public ResponseEntity<SubmitEmailResponse> submitEmail(@Valid @RequestBody SubmitEmailRequest request) {
        Email email = emailService.submit(request.from(), request.to(), request.cc(), request.bcc(),
                request.subject(), request.body(), request.contentType());
        return ResponseEntity.accepted()
                .location(URI.create("/api/emails/" + email.id()))
                .body(SubmitEmailResponse.from(email));
    }

    @GetMapping("/{emailId}")
    public EmailResponse getEmail(@PathVariable UUID emailId) {
        return EmailResponse.from(emailService.getEmail(emailId));
    }

    @GetMapping("/{emailId}/attempts")
    public List<AttemptResponse> getAttempts(@PathVariable UUID emailId) {
        return emailService.getAttempts(emailId).stream().map(AttemptResponse::from).toList();
    }

    @GetMapping
    public EmailPageResponse listEmails(@RequestParam(required = false) String status,
                                        @RequestParam(defaultValue = "0") int page,
                                        @RequestParam(defaultValue = "20") int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page must be >= 0 and size must be between 1 and " + MAX_PAGE_SIZE);
        }
        EmailStatus statusFilter = parseStatus(status);
        List<EmailResponse> items = emailService.list(statusFilter, page, size).stream()
                .map(EmailResponse::from).toList();
        long totalItems = emailService.count(statusFilter);
        int totalPages = (int) Math.ceil(totalItems / (double) size);
        return new EmailPageResponse(items, page, size, totalItems, totalPages);
    }

    private static EmailStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return EmailStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unknown status '" + status + "'. Allowed: PENDING, PROCESSING, RETRY_SCHEDULED, SENT, FAILED");
        }
    }
}
