package com.mailow.service;

import com.mailow.config.MailowProperties;
import com.mailow.model.AttemptStatus;
import com.mailow.model.Email;
import com.mailow.repository.EmailAttemptRepository;
import com.mailow.repository.EmailRepository;
import com.mailow.smtp.SmtpDeliveryException;
import com.mailow.smtp.SmtpSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

/**
 * Runs one delivery attempt for a job that a worker has already claimed.
 *
 * Important: the SMTP call is deliberately NOT inside a database transaction. SMTP and PostgreSQL
 * cannot commit atomically, so there is a window where the server has accepted the message but we
 * have not yet recorded SENT. If the process dies in that window the lease expires and the email is
 * sent again. Mailow therefore gives at-least-once delivery, never exactly-once.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    private final EmailRepository emailRepository;
    private final EmailAttemptRepository emailAttemptRepository;
    private final SmtpSender smtpSender;
    private final MailowProperties.Retry retryConfig;
    private final MailowProperties.Worker workerConfig;

    public DeliveryService(EmailRepository emailRepository, EmailAttemptRepository emailAttemptRepository,
                           SmtpSender smtpSender, MailowProperties properties) {
        this.emailRepository = emailRepository;
        this.emailAttemptRepository = emailAttemptRepository;
        this.smtpSender = smtpSender;
        this.retryConfig = properties.retry();
        this.workerConfig = properties.worker();
    }

    /** Claims one eligible email, if any. */
    public Optional<Email> claimNext() {
        return emailRepository.claimNext(workerConfig.leaseSeconds());
    }

    /** Moves abandoned jobs that have no attempts left to FAILED. */
    public void recoverAbandonedJobs() {
        int failed = emailRepository.failExhaustedAbandonedJobs();
        if (failed > 0) {
            log.warn("Marked {} abandoned email(s) as FAILED (lease expired, no attempts left)", failed);
        }
    }

    public void deliver(Email email) {
        int attemptNumber = email.attempts(); // already incremented by claimNext
        UUID attemptId = emailAttemptRepository.start(email.id(), attemptNumber);

        try {
            String smtpResponse = smtpSender.send(email);
            boolean recorded = emailRepository.markSent(email.id(), attemptNumber);
            emailAttemptRepository.complete(attemptId, AttemptStatus.SENT, smtpResponse, null);
            if (recorded) {
                log.info("Email {} sent on attempt {} ({})", email.id(), attemptNumber, smtpResponse);
            } else {
                log.warn("Email {} was sent on attempt {} but its lease had been taken over; "
                        + "state not updated (possible duplicate delivery)", email.id(), attemptNumber);
            }
        } catch (SmtpDeliveryException failure) {
            handleFailure(email, attemptNumber, attemptId, failure);
        }
    }

    private void handleFailure(Email email, int attemptNumber, UUID attemptId, SmtpDeliveryException failure) {
        boolean retriesExhausted = attemptNumber >= email.maxAttempts();
        String smtpResponse = failure.getSmtpReplyCode() == null ? null : failure.getSmtpReplyCode().toString();

        if (failure.isPermanent() || retriesExhausted) {
            String reason = failure.isPermanent()
                    ? failure.getMessage()
                    : "Retry limit reached. Last error: " + failure.getMessage();
            emailRepository.markFailed(email.id(), attemptNumber, reason);
            emailAttemptRepository.complete(attemptId,
                    failure.isPermanent() ? AttemptStatus.PERMANENT_FAILURE : AttemptStatus.TEMPORARY_FAILURE,
                    smtpResponse, failure.getMessage());
            log.warn("Email {} FAILED after attempt {}: {}", email.id(), attemptNumber, reason);
            return;
        }

        long delaySeconds = computeBackoffSeconds(attemptNumber);
        emailRepository.markRetryScheduled(email.id(), attemptNumber, delaySeconds, failure.getMessage());
        emailAttemptRepository.complete(attemptId, AttemptStatus.TEMPORARY_FAILURE, smtpResponse, failure.getMessage());
        log.info("Email {} attempt {} failed temporarily, retrying in {}s: {}",
                email.id(), attemptNumber, delaySeconds, failure.getMessage());
    }

    /** baseDelay * 2^(attempt-1), capped: 30s, 60s, 120s, 240s, ... */
    long computeBackoffSeconds(int attemptNumber) {
        int exponent = Math.min(attemptNumber - 1, 20);
        long delay = (long) retryConfig.baseDelaySeconds() << exponent;
        return Math.min(delay, retryConfig.maxDelaySeconds());
    }
}
