# Mailow development log

## Done
- Stage 1: submission endpoint, validation, `emails` table, PENDING persistence
- Stage 2: Jakarta Mail sender (TEXT + HTML, auth, timeouts)
- Stage 3: DB queue, configurable worker threads, `FOR UPDATE SKIP LOCKED` claiming
- Stage 4: SMTP failure classification (4xx/5xx/network), exponential backoff, retry limit
- Stage 5: `emailAttempts` history, status / attempts / list endpoints
- Stage 6 (core): lease-based recovery, compare-and-set state updates, graceful shutdown, queue index

## Decisions
- Queue claim is one `UPDATE ... WHERE id = (SELECT ... FOR UPDATE SKIP LOCKED)` statement; attempts++ at claim time.
- SMTP call is outside any DB transaction; delivery is at-least-once (duplicate possible after crash between SMTP accept and SENT write).
- Recipients stored as `text[]` (simple; revisit if per-recipient status is needed).
- Unknown/unclassifiable errors are treated as temporary.
- Auth failures (SMTP 535) are classified permanent by reply code.

## Remaining / not yet verified
- Not compiled or run yet (build sandbox had no network). First step: `mvn compile`, then manual curl tests.
- Stage 7 items: authentication, idempotency keys, rate limits, tests, Docker.
