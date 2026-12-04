package com.mailow.smtp;

import com.mailow.config.MailowProperties;
import com.mailow.model.ContentType;
import com.mailow.model.Email;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.eclipse.angus.mail.smtp.SMTPSenderFailedException;
import org.eclipse.angus.mail.smtp.SMTPTransport;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Properties;

/**
 * The only class that knows about SMTP. It takes an Email, delivers it, and either returns the
 * server's final reply or throws an already-classified SmtpDeliveryException. Queue and worker
 * code never touch Jakarta Mail types.
 */
@Component
public class SmtpSender {

    private final MailowProperties.Smtp smtpConfig;
    private final Session session;

    public SmtpSender(MailowProperties properties) {
        this.smtpConfig = properties.smtp();
        this.session = Session.getInstance(buildSessionProperties(smtpConfig));
    }

    private static Properties buildSessionProperties(MailowProperties.Smtp config) {
        Properties props = new Properties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.host", config.host());
        props.put("mail.smtp.port", String.valueOf(config.port()));
        props.put("mail.smtp.auth", String.valueOf(config.hasCredentials()));
        props.put("mail.smtp.starttls.enable", String.valueOf(config.startTls()));
        props.put("mail.smtp.connectiontimeout", String.valueOf(config.connectionTimeoutMs()));
        props.put("mail.smtp.timeout", String.valueOf(config.readTimeoutMs()));
        props.put("mail.smtp.writetimeout", String.valueOf(config.readTimeoutMs()));
        return props;
    }

    /** @return the SMTP server's final reply, e.g. "250 2.0.0 Ok: queued as 4F2A1" */
    public String send(Email email) throws SmtpDeliveryException {
        try {
            MimeMessage message = buildMessage(email);
            try (SMTPTransport transport = (SMTPTransport) session.getTransport("smtp")) {
                transport.connect(smtpConfig.host(), smtpConfig.port(),
                        smtpConfig.hasCredentials() ? smtpConfig.username() : null,
                        smtpConfig.hasCredentials() ? smtpConfig.password() : null);
                transport.sendMessage(message, message.getAllRecipients());
                return transport.getLastServerResponse().trim();
            }
        } catch (MessagingException | RuntimeException exception) {
            throw classify(exception);
        }
    }

    private MimeMessage buildMessage(Email email) throws MessagingException {
        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(email.sender()));
        message.setRecipients(Message.RecipientType.TO, toAddresses(email.recipients()));
        message.setRecipients(Message.RecipientType.CC, toAddresses(email.cc()));
        message.setRecipients(Message.RecipientType.BCC, toAddresses(email.bcc()));
        message.setSubject(email.subject(), "UTF-8");
        if (email.contentType() == ContentType.HTML) {
            message.setContent(email.body(), "text/html; charset=UTF-8");
        } else {
            message.setText(email.body(), "UTF-8");
        }
        message.saveChanges();
        return message;
    }

    private static InternetAddress[] toAddresses(List<String> addresses) throws AddressException {
        InternetAddress[] result = new InternetAddress[addresses.size()];
        for (int index = 0; index < result.length; index++) {
            result[index] = new InternetAddress(addresses.get(index));
        }
        return result;
    }

    // ------------------------------------------------------------------ failure classification

    /**
     * Decides temporary vs permanent from what actually happened:
     *  1. If the server sent an SMTP reply code anywhere in the exception chain: 4xx = temporary, 5xx = permanent.
     *  2. Otherwise look at the exception type: bad addresses and rejected credentials are permanent,
     *     network-level problems (connect failures, timeouts, I/O errors) are temporary.
     *  3. Anything unrecognised is treated as temporary, because retrying is safer than silently dropping mail.
     */
    private SmtpDeliveryException classify(Exception exception) {
        Integer replyCode = findReplyCode(exception);
        String description = describe(exception, replyCode);

        if (replyCode != null) {
            if (replyCode >= 500) {
                return new SmtpDeliveryException(true, replyCode, description, exception);
            }
            if (replyCode >= 400) {
                return new SmtpDeliveryException(false, replyCode, description, exception);
            }
        }
        if (hasCause(exception, AddressException.class) || exception instanceof AuthenticationFailedException) {
            return new SmtpDeliveryException(true, replyCode, description, exception);
        }
        // Connect failures, SocketTimeoutException, other IOExceptions, unknown errors: retry.
        return new SmtpDeliveryException(false, replyCode, description, exception);
    }

    private static Integer findReplyCode(Throwable root) {
        Deque<Throwable> toVisit = new ArrayDeque<>();
        toVisit.add(root);
        int visited = 0;
        while (!toVisit.isEmpty() && visited++ < 20) {
            Throwable current = toVisit.poll();
            if (current instanceof SMTPAddressFailedException e && e.getReturnCode() > 0) {
                return e.getReturnCode();
            }
            if (current instanceof SMTPSenderFailedException e && e.getReturnCode() > 0) {
                return e.getReturnCode();
            }
            if (current instanceof SMTPSendFailedException e && e.getReturnCode() > 0) {
                return e.getReturnCode();
            }
            if (current instanceof MessagingException e && e.getNextException() != null) {
                toVisit.add(e.getNextException());
            }
            if (current.getCause() != null) {
                toVisit.add(current.getCause());
            }
        }
        return null;
    }

    private static boolean hasCause(Throwable root, Class<? extends Throwable> type) {
        Throwable current = root;
        for (int depth = 0; current != null && depth < 20; depth++, current = current.getCause()) {
            if (type.isInstance(current)) {
                return true;
            }
        }
        return false;
    }

    private static String describe(Exception exception, Integer replyCode) {
        String type = exception.getClass().getSimpleName();
        String detail = exception.getMessage() == null ? "" : exception.getMessage();
        String prefix = replyCode == null ? "" : "SMTP " + replyCode + ": ";
        String ioHint = hasCause(exception, IOException.class) ? " (network error)" : "";
        return prefix + type + ": " + detail + ioHint;
    }
}
