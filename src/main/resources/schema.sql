-- Unquoted camelCase identifiers: PostgreSQL stores them lowercased and matches
-- them case-insensitively, so camelCase in SQL text and JDBC labels works consistently.

CREATE TABLE IF NOT EXISTS emails (
    id              uuid         PRIMARY KEY,
    sender          varchar(320) NOT NULL,
    recipients      text[]       NOT NULL,
    cc              text[]       NOT NULL DEFAULT '{}',
    bcc             text[]       NOT NULL DEFAULT '{}',
    subject         varchar(998) NOT NULL,
    body            text         NOT NULL,
    contentType     varchar(10)  NOT NULL CHECK (contentType IN ('TEXT', 'HTML')),
    status          varchar(20)  NOT NULL CHECK (status IN ('PENDING', 'PROCESSING', 'RETRY_SCHEDULED', 'SENT', 'FAILED')),
    attempts        integer      NOT NULL DEFAULT 0,
    maxAttempts     integer      NOT NULL,
    nextAttemptAt   timestamptz  NOT NULL DEFAULT now(),
    lockedUntil     timestamptz,
    lastError       text,
    createdAt       timestamptz  NOT NULL DEFAULT now(),
    updatedAt       timestamptz  NOT NULL DEFAULT now()
);

-- Supports the queue claim query (eligible jobs ordered by due time) and status listing.
CREATE INDEX IF NOT EXISTS emailsQueueIdx ON emails (status, nextAttemptAt);
CREATE INDEX IF NOT EXISTS emailsCreatedAtIdx ON emails (createdAt DESC);

CREATE TABLE IF NOT EXISTS emailAttempts (
    id              uuid         PRIMARY KEY,
    emailId         uuid         NOT NULL REFERENCES emails (id),
    attemptNumber   integer      NOT NULL,
    status          varchar(30)  NOT NULL,
    startedAt       timestamptz  NOT NULL DEFAULT now(),
    completedAt     timestamptz,
    smtpResponse    text,
    errorMessage    text,
    UNIQUE (emailId, attemptNumber)
);
