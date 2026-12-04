package com.mailow.repository;

import com.mailow.model.ContentType;
import com.mailow.model.Email;
import com.mailow.model.EmailStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.sql.Array;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * All SQL for the emails table. This table doubles as the job queue:
 * a row is a job, and (status, nextAttemptAt) decides whether it is eligible.
 */
@Repository
public class EmailRepository {

    private static final String SELECT_COLUMNS =
            "id, sender, recipients, cc, bcc, subject, body, contentType, status, attempts, "
                    + "maxAttempts, nextAttemptAt, lastError, createdAt, updatedAt";

    private final JdbcTemplate jdbcTemplate;

    public EmailRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    private static final RowMapper<Email> EMAIL_MAPPER = (rs, rowNum) -> new Email(
            rs.getObject("id", UUID.class),
            rs.getString("sender"),
            toList(rs.getArray("recipients")),
            toList(rs.getArray("cc")),
            toList(rs.getArray("bcc")),
            rs.getString("subject"),
            rs.getString("body"),
            ContentType.valueOf(rs.getString("contentType")),
            EmailStatus.valueOf(rs.getString("status")),
            rs.getInt("attempts"),
            rs.getInt("maxAttempts"),
            rs.getTimestamp("nextAttemptAt").toInstant(),
            rs.getString("lastError"),
            rs.getTimestamp("createdAt").toInstant(),
            rs.getTimestamp("updatedAt").toInstant());

    private static List<String> toList(Array sqlArray) throws SQLException {
        if (sqlArray == null) {
            return List.of();
        }
        return new ArrayList<>(Arrays.asList((String[]) sqlArray.getArray()));
    }

    // ---------------------------------------------------------------- submission / reads

    public void insert(UUID id, String sender, List<String> recipients, List<String> cc, List<String> bcc,
                       String subject, String body, ContentType contentType, int maxAttempts) {
        String sql = "INSERT INTO emails (id, sender, recipients, cc, bcc, subject, body, contentType, "
                + "status, attempts, maxAttempts) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', 0, ?)";
        jdbcTemplate.update(connection -> {
            var statement = connection.prepareStatement(sql);
            statement.setObject(1, id);
            statement.setString(2, sender);
            statement.setArray(3, connection.createArrayOf("text", recipients.toArray()));
            statement.setArray(4, connection.createArrayOf("text", cc.toArray()));
            statement.setArray(5, connection.createArrayOf("text", bcc.toArray()));
            statement.setString(6, subject);
            statement.setString(7, body);
            statement.setString(8, contentType.name());
            statement.setInt(9, maxAttempts);
            return statement;
        });
    }

    public Optional<Email> findById(UUID id) {
        List<Email> rows = jdbcTemplate.query(
                "SELECT " + SELECT_COLUMNS + " FROM emails WHERE id = ?", EMAIL_MAPPER, id);
        return rows.stream().findFirst();
    }

    public List<Email> list(EmailStatus status, int limit, int offset) {
        if (status == null) {
            return jdbcTemplate.query("SELECT " + SELECT_COLUMNS
                    + " FROM emails ORDER BY createdAt DESC, id LIMIT ? OFFSET ?", EMAIL_MAPPER, limit, offset);
        }
        return jdbcTemplate.query("SELECT " + SELECT_COLUMNS
                + " FROM emails WHERE status = ? ORDER BY createdAt DESC, id LIMIT ? OFFSET ?",
                EMAIL_MAPPER, status.name(), limit, offset);
    }

    public long count(EmailStatus status) {
        Long total = status == null
                ? jdbcTemplate.queryForObject("SELECT count(*) FROM emails", Long.class)
                : jdbcTemplate.queryForObject("SELECT count(*) FROM emails WHERE status = ?", Long.class, status.name());
        return total == null ? 0 : total;
    }

    // ---------------------------------------------------------------- queue operations

    /**
     * Atomically claims the next eligible job.
     *
     * The inner SELECT ... FOR UPDATE SKIP LOCKED locks one eligible row and silently skips rows
     * that other workers have already locked. The outer UPDATE flips it to PROCESSING and sets a
     * lease, all in one statement (so one implicit transaction): two workers can never get the same row.
     *
     * Eligible = due PENDING / RETRY_SCHEDULED rows, or PROCESSING rows whose lease has expired
     * (the worker that claimed them presumably crashed). The attempts counter is incremented at claim
     * time, so a crash mid-attempt still counts as an attempt.
     */
    public Optional<Email> claimNext(int leaseSeconds) {
        String sql = "UPDATE emails SET status = 'PROCESSING', attempts = attempts + 1, "
                + "lockedUntil = now() + (? * interval '1 second'), updatedAt = now() "
                + "WHERE id = (SELECT id FROM emails "
                + "            WHERE (status IN ('PENDING', 'RETRY_SCHEDULED') AND nextAttemptAt <= now()) "
                + "               OR (status = 'PROCESSING' AND lockedUntil < now() AND attempts < maxAttempts) "
                + "            ORDER BY nextAttemptAt "
                + "            LIMIT 1 "
                + "            FOR UPDATE SKIP LOCKED) "
                + "RETURNING " + SELECT_COLUMNS;
        return jdbcTemplate.query(sql, EMAIL_MAPPER, leaseSeconds).stream().findFirst();
    }

    /**
     * Abandoned jobs (lease expired) that already used all their attempts are never re-claimed;
     * this moves them to FAILED so they do not sit in PROCESSING forever.
     */
    public int failExhaustedAbandonedJobs() {
        return jdbcTemplate.update("UPDATE emails SET status = 'FAILED', lockedUntil = NULL, updatedAt = now(), "
                + "lastError = 'Processing lease expired and maximum attempts were exhausted' "
                + "WHERE status = 'PROCESSING' AND lockedUntil < now() AND attempts >= maxAttempts");
    }

    // The "AND status = 'PROCESSING' AND attempts = ?" guard makes each update a compare-and-set:
    // if the lease expired and another worker took over (attempts changed), this stale worker's
    // write affects 0 rows and cannot overwrite the newer state.

    public boolean markSent(UUID id, int attemptNumber) {
        return jdbcTemplate.update("UPDATE emails SET status = 'SENT', lockedUntil = NULL, lastError = NULL, "
                + "updatedAt = now() WHERE id = ? AND status = 'PROCESSING' AND attempts = ?",
                id, attemptNumber) == 1;
    }

    public boolean markRetryScheduled(UUID id, int attemptNumber, long delaySeconds, String lastError) {
        return jdbcTemplate.update("UPDATE emails SET status = 'RETRY_SCHEDULED', lockedUntil = NULL, "
                + "nextAttemptAt = now() + (? * interval '1 second'), lastError = ?, updatedAt = now() "
                + "WHERE id = ? AND status = 'PROCESSING' AND attempts = ?",
                delaySeconds, lastError, id, attemptNumber) == 1;
    }

    public boolean markFailed(UUID id, int attemptNumber, String lastError) {
        return jdbcTemplate.update("UPDATE emails SET status = 'FAILED', lockedUntil = NULL, lastError = ?, "
                + "updatedAt = now() WHERE id = ? AND status = 'PROCESSING' AND attempts = ?",
                lastError, id, attemptNumber) == 1;
    }
}
