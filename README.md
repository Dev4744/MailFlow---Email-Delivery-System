# Mailow

Asynchronous outbound email delivery backend: Java 17, Spring Boot, PostgreSQL (database-backed queue), Jakarta Mail.

## Run

1. Create the database (tables are created automatically on startup):
   ```
   createdb mailow
   ```
2. Start a local SMTP sink so you can see delivered mail without a real provider:
   ```
   pip install aiosmtpd
   python -m aiosmtpd -n -l localhost:1025
   ```
   (Or point `mailow.smtp.*` / the `MAILOW_SMTP_*` env vars at a real server.)
3. Start Mailow:
   ```
   export MAILOW_DB_PASSWORD=yourPassword   # if different from the default
   mvn spring-boot:run
   ```

Configuration lives in `src/main/resources/application.properties`
(worker count, lease, retry limits, SMTP, DB).

## Try it

```
curl -i -X POST localhost:8080/api/emails -H 'Content-Type: application/json' -d '{
  "from": "noreply@example.com",
  "to": ["customer@example.com"],
  "subject": "Order Confirmation",
  "body": "Your order has been confirmed.",
  "contentType": "TEXT"
}'

curl localhost:8080/api/emails/{id}
curl localhost:8080/api/emails/{id}/attempts
curl 'localhost:8080/api/emails?status=SENT&page=0&size=20'
```

Test retries: stop the SMTP sink, submit an email, and watch `RETRY_SCHEDULED` with growing
`nextAttemptAt` (30s, 60s, 120s, ...). For a quicker run set `mailow.retry.baseDelaySeconds=2`.
Test a crash: kill -9 the app while an email is `PROCESSING`; after `leaseSeconds` it is re-claimed.

## Layout

```
com.mailow
  api/         REST controller, request/response records, error handler
  config/      MailowProperties (typed mailow.* config)
  model/       Email, EmailAttempt, status enums
  repository/  JdbcTemplate SQL: EmailRepository (also the queue), EmailAttemptRepository
  service/     EmailService (API side), DeliveryService (worker side)
  smtp/        SmtpSender (Jakarta Mail + failure classification)
  worker/      EmailWorkerManager (worker threads)
```

## Naming convention

camelCase everywhere we control it: Java fields/methods/records, JSON fields, SQL columns and tables
(`nextAttemptAt`, `emailAttempts`), and `mailow.*` property keys. Class names stay PascalCase and
packages lowercase (Java language convention). Constants and enum values stay UPPER_SNAKE.
PostgreSQL folds unquoted identifiers to lowercase, so never quote them in SQL.
