package com.mailow.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Typed view of every "mailow.*" property. Keeps configuration separate from business logic. */
@ConfigurationProperties(prefix = "mailow")
public record MailowProperties(Smtp smtp, Worker worker, Retry retry) {

    public record Smtp(String host, int port, String username, String password,
                       boolean startTls, int connectionTimeoutMs, int readTimeoutMs) {
        public boolean hasCredentials() {
            return username != null && !username.isBlank();
        }
    }

    public record Worker(int count, long pollIntervalMs, int leaseSeconds) {}

    public record Retry(int maxAttempts, int baseDelaySeconds, int maxDelaySeconds) {}
}
