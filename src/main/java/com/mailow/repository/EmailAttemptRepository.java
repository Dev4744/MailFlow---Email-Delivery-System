package com.mailow.repository;

import com.mailow.model.AttemptStatus;
import com.mailow.model.EmailAttempt;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

@Repository
public class EmailAttemptRepository {

    private static final RowMapper<EmailAttempt> ATTEMPT_MAPPER = (rs, rowNum) -> {
        Timestamp completedAt = rs.getTimestamp("completedAt");
        return new EmailAttempt(
                rs.getObject("id", UUID.class),
                rs.getObject("emailId", UUID.class),
                rs.getInt("attemptNumber"),
                AttemptStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("startedAt").toInstant(),
                completedAt == null ? null : completedAt.toInstant(),
                rs.getString("smtpResponse"),
                rs.getString("errorMessage"));
    };

    private final JdbcTemplate jdbcTemplate;

    public EmailAttemptRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** Written before the SMTP call, so a crash mid-attempt leaves a visible IN_PROGRESS record. */
    public UUID start(UUID emailId, int attemptNumber) {
        UUID attemptId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO emailAttempts (id, emailId, attemptNumber, status) VALUES (?, ?, ?, ?)",
                attemptId, emailId, attemptNumber, AttemptStatus.IN_PROGRESS.name());
        return attemptId;
    }

    public void complete(UUID attemptId, AttemptStatus status, String smtpResponse, String errorMessage) {
        jdbcTemplate.update("UPDATE emailAttempts SET status = ?, completedAt = now(), smtpResponse = ?, "
                + "errorMessage = ? WHERE id = ?", status.name(), smtpResponse, errorMessage, attemptId);
    }

    public List<EmailAttempt> findByEmailId(UUID emailId) {
        return jdbcTemplate.query("SELECT id, emailId, attemptNumber, status, startedAt, completedAt, "
                + "smtpResponse, errorMessage FROM emailAttempts WHERE emailId = ? ORDER BY attemptNumber",
                ATTEMPT_MAPPER, emailId);
    }
}
