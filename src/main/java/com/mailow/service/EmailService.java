package com.mailow.service;

import com.mailow.config.MailowProperties;
import com.mailow.model.ContentType;
import com.mailow.model.Email;
import com.mailow.model.EmailAttempt;
import com.mailow.model.EmailStatus;
import com.mailow.repository.EmailAttemptRepository;
import com.mailow.repository.EmailRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/** Used by the REST layer: submit an email, read status, read history. Never touches SMTP. */
@Service
public class EmailService {

    private final EmailRepository emailRepository;
    private final EmailAttemptRepository emailAttemptRepository;
    private final MailowProperties properties;

    public EmailService(EmailRepository emailRepository, EmailAttemptRepository emailAttemptRepository,
                        MailowProperties properties) {
        this.emailRepository = emailRepository;
        this.emailAttemptRepository = emailAttemptRepository;
        this.properties = properties;
    }

    /** Persists the email as PENDING. Returns only after the INSERT has committed. */
    public Email submit(String from, List<String> to, List<String> cc, List<String> bcc,
                        String subject, String body, ContentType contentType) {
        UUID id = UUID.randomUUID();
        emailRepository.insert(id, from.trim(), trimAll(to), trimAll(cc), trimAll(bcc),
                subject, body, contentType == null ? ContentType.TEXT : contentType,
                properties.retry().maxAttempts());
        return emailRepository.findById(id).orElseThrow();
    }

    public Email getEmail(UUID id) {
        return emailRepository.findById(id).orElseThrow(() -> new EmailNotFoundException(id));
    }

    public List<EmailAttempt> getAttempts(UUID id) {
        getEmail(id); // 404 if the email does not exist
        return emailAttemptRepository.findByEmailId(id);
    }

    public List<Email> list(EmailStatus status, int page, int size) {
        return emailRepository.list(status, size, page * size);
    }

    public long count(EmailStatus status) {
        return emailRepository.count(status);
    }

    private static List<String> trimAll(List<String> addresses) {
        return addresses == null ? List.of() : addresses.stream().map(String::trim).toList();
    }
}
