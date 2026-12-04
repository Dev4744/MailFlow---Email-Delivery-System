package com.mailow.smtp;

/** Thrown by SmtpSender when delivery fails. Already classified as temporary or permanent. */
public class SmtpDeliveryException extends Exception {

    private final boolean permanent;
    private final Integer smtpReplyCode;

    public SmtpDeliveryException(boolean permanent, Integer smtpReplyCode, String message, Throwable cause) {
        super(message, cause);
        this.permanent = permanent;
        this.smtpReplyCode = smtpReplyCode;
    }

    public boolean isPermanent() {
        return permanent;
    }

    /** The SMTP reply code (e.g. 450, 550) when the server sent one, otherwise null. */
    public Integer getSmtpReplyCode() {
        return smtpReplyCode;
    }
}
