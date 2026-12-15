# PayGuard · payments with fraud detection

PayGuard simulates a fintech platform where merchants accept payments, every transaction is scored by a fraud model
in real time, risky ones go to a human review queue, and finance teams reconcile payouts. Spring Boot 3 API + React UI.



![architecture](docs/architecture.svg)

## Quick start

Needs Docker Desktop. One command:

```
docker compose up --build
```

Open **http://localhost:8080** and click a demo account (password `Demo@1234`):

| Account | Role | Can do |
|---|---|---|
| admin@payguard.demo | MERCHANT_ADMIN | everything for the merchant: payments, refunds, team, API keys, audit |
| analyst@payguard.demo | MERCHANT_ANALYST | create / cancel payments, reconciliation |
| reviewer@payguard.demo | FRAUD_REVIEWER | approve / block payments in the review queue |
| support@payguard.demo | SUPPORT | read-only: payments, team, audit log |
| platform@payguard.demo | PLATFORM_ADMIN | admin + metrics endpoints (`/actuator/prometheus`) |

API docs (Swagger UI): http://localhost:8080/swagger-ui.html · Health: `/actuator/health`

Kubernetes (Docker Desktop with Kubernetes enabled):

```
docker build -t payguard:local .
kubectl apply -f k8s/payguard.yaml
kubectl -n payguard port-forward svc/payguard 8080:80
```

### Develop with hot reload

```
docker compose up postgres redis          # databases only
cd backend && mvn spring-boot:run         # API on :8080
cd frontend && npm install && npm run dev # UI on :5173 (proxies /api to :8080)
```

## Features

- **Identity**: merchant (tenant) registration, login, JWT access token (15 min) + rotating refresh token (7 days, hash stored), 5 roles enforced with `@PreAuthorize`, SANDBOX/PRODUCTION environment per merchant, audit trail for sensitive actions, team management, API keys (shown once, hash stored).
- **Payments**: create with `Idempotency-Key`, states `CREATED → PENDING → AUTHORIZED → CAPTURED / FAILED / REFUNDED / CANCELLED`, per-payment timeline, refund, cancel.
- **Fraud**: synchronous scoring before authorization. Bands: `0.00-0.29 APPROVE`, `0.30-0.69 REVIEW`, `0.70-1.00 BLOCK`. Result has score, band, model version and plain-language reasons. REVIEW goes to the review queue with reviewer identity + audit history. BLOCK is rejected and alerted.
- **Redis (cache / coordination only)**: fraud-score cache (key = model version + hash of non-personal features, TTL 60 s), per-IP rate limiting (`INCR`+`EXPIRE`), idempotency in-flight lock (`SET NX EX`), webhook de-duplication (`SET NX EX`). Every use degrades gracefully: if Redis is down, scoring calls the model directly, rate limiting uses an in-memory counter, idempotency and webhooks fall back to PostgreSQL constraints. Redis is never the source of truth.
- **Webhooks**: `POST /api/webhooks/stripe` verifies a Stripe-style `t=…,v1=…` HMAC-SHA256 signature (5 min tolerance) and processes each event id once. The sandbox "Simulate capture webhook" button sends a really signed event through this path.
- **Reconciliation**: nightly job (and manual button) matches captured payments with a simulated processor report → `MATCHED / UNMATCHED / DISCREPANCY`, creates settlements with fees.
- **Notifications**: domain events → in-app notifications per role (toasts + notification center). E-mail is simulated (logged).
- **UI**: branded PayGuard identity, merchant name + short id + environment badge + user + role in the header on every page, dashboard with charts, filterable payments with detail drawer and timeline, fraud review queue, risk gauge, "try the scoring model" what-if panel, reconciliation, notifications, settings (profile, team & roles, API keys, webhooks), audit log, dark mode, skeleton/empty/error states.
- **Observability**: correlation id on every request/response/log line (`X-Correlation-Id`), JSON logs (`LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`, enabled in compose/k8s), Micrometer metrics at `/actuator/prometheus` (`payguard.fraud.cache{result}`, `payguard.fraud.decisions{decision}`, `payguard.payments.created{status}`, `payguard.webhook{result}`, `payguard.rate_limit.rejected`), health + readiness/liveness probes.
- **DevOps**: multi-stage Dockerfile (non-root), docker-compose, Kubernetes manifests, Render blueprint, GitHub Actions CI (backend tests incl. Testcontainers, frontend build, docker build).

## What is real and what is simulated

| Real | Simulated / not implemented |
|---|---|
| JWT auth, RBAC, tenant isolation, audit log | Payment gateway (`SimulatedGateway`; a Stripe adapter would implement `PaymentGateway`) |
| PostgreSQL schema + Flyway migration | Settlement report from the processor (deterministic fake) |
| Idempotency, webhook signature + dedup | E-mail delivery (logged only) |
| Redis cache/rate limit/locks with fallback | Fraud model quality: logistic regression with hand-calibrated weights on **synthetic** rules |
| Fraud scoring, review workflow | **Not implemented:** Kafka + outbox, separate microservices, API gateway (Spring Cloud Gateway), gRPC, ONNX/PMML runtime, Terraform, distributed tracing, MFA |

Planned next steps: publish the domain events to Kafka with a transactional outbox, split fraud scoring into its own service, load an ONNX model with ONNX Runtime, add OpenTelemetry tracing.

## Architecture

Modular monolith: one Spring Boot app, packages with clear boundaries (`identity`, `payments`, `fraud`, `notifications`, `reconciliation`, `dashboard`, `demo`), one PostgreSQL database (tables grouped by module, no cross-module foreign keys except to `merchants`/`users`), one Redis. Modules talk through services and Spring `ApplicationEvent`s (`DomainEvent`), which is the seam where Kafka would plug in.

```
Browser (React, HashRouter) ──> Spring Boot (serves the React build too)
                                  ├─ CorrelationIdFilter → RateLimitFilter (Redis) → JwtAuthFilter
                                  ├─ identity   (users, merchants, refresh tokens, audit, API keys)
                                  ├─ payments   (idempotency, gateway adapter, webhooks, timeline)
                                  ├─ fraud      (model, Redis score cache, review queue)
                                  ├─ notifications (listens to DomainEvent)
                                  ├─ reconciliation (nightly job)
                                  └─ PostgreSQL (truth)   Redis (cache + coordination)
```

### Key decisions and trade-offs

1. **Modular monolith instead of microservices.** One deployable, one transaction around "create payment + score + authorize". Easier to run and demo; the packages are shaped so they can be split later. Trade-off: no independent scaling.
2. **Fraud check is synchronous.** The payment cannot be authorized before it is scored. If the fraud module failed, the payment fails (fail-closed). Redis being down does **not** fail it (fail-open for the cache only).
3. **Idempotency**: PostgreSQL `UNIQUE(merchant_id, idem_key)` is the guarantee; Redis `SET NX EX` only rejects concurrent duplicates faster. Same key + different body → `422`.
4. **Webhooks**: signature first, then de-duplication by event id, then state change. Old timestamps are rejected (replay protection).
5. **Money is `NUMERIC(19,2)`/`BigDecimal`**, never float. The model uses `double` only for the score.
6. **No card data** is ever received or stored. A real integration would use Stripe Elements / PaymentIntents so card numbers never touch this server (minimal PCI scope).
7. **Refresh tokens** are stored hashed and rotated; the access token lives in memory in the SPA, the refresh token in `localStorage` (trade-off: simple, but exposed to XSS; an `HttpOnly` cookie would be stronger).

## Event catalog (in-process today)

| Event | Raised when | Notified roles |
|---|---|---|
| PAYMENT_AUTHORIZED / CAPTURED / FAILED / REFUNDED | payment state changes | admin, analyst, platform admin |
| FRAUD_REVIEW_REQUIRED | score in REVIEW band | fraud reviewer, admin |
| FRAUD_BLOCKED | score in BLOCK band | reviewer, admin, analyst |
| SETTLEMENT_CREATED / RECONCILIATION_DISCREPANCY | reconciliation run | admin, analyst |

Each carries type, merchant id, payment id, reference, message (and the correlation id is in the logs).

## Environment variables

| Variable | Default | Meaning |
|---|---|---|
| `DB_HOST` `DB_PORT` `DB_NAME` `DB_USER` `DB_PASSWORD` | localhost / 5432 / payguard / payguard / payguard | PostgreSQL |
| `REDIS_URL` | redis://localhost:6379 | Redis (optional at runtime) |
| `JWT_SECRET` | dev value | **Set a long random secret (32+ chars) in any shared environment** |
| `WEBHOOK_SECRET` | dev value | Webhook signing secret |
| `RATE_LIMIT_PER_MINUTE` | 300 | per IP, `/api/**` |
| `CORS_ORIGINS` | localhost:5173,8080 | allowed browser origins |
| `DEMO_SEED` | true | create "Acme Commerce" demo data on an empty database |
| `PORT` | 8080 | HTTP port |
| `LOGGING_STRUCTURED_FORMAT_CONSOLE` | (off) | set `ecs` for JSON logs |

Secrets are never committed: compose/k8s contain **demo-only** values to change before any real use.

## Tests

```
cd backend && mvn verify
```

- `FraudModelTest`: decision bands and boundaries, explainability reasons
- `WebhookSignatureTest`: valid / tampered / wrong secret / old timestamp
- `PaymentFlowTest`: end to end on real PostgreSQL (Testcontainers) with **Redis deliberately unreachable**: auth required, approve, block, idempotent replay, key reuse with a different body, bad webhook signature, signed webhook + de-duplication. Skipped automatically without Docker.

Load-test plan: k6 script hitting `POST /api/payments` (unique keys) and `POST /api/fraud/score` at 50 → 200 virtual users; watch p95 latency, `payguard.fraud.cache` hit ratio, rate-limit rejections. (Plan only, not implemented.)

## Security notes

JWT validated on every request, RBAC with `@PreAuthorize`, every query scoped by the merchant id from the token, BCrypt passwords, validation on all DTOs, one error format without stack traces, rate limiting, restricted CORS, `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, audit log with IP and correlation id, webhook signature + replay window, no raw card data, no secrets in the repo. Not done: MFA, account lockout, CSP header, secret manager integration.

## Demo script (3-5 minutes)

1. **Login page** (30 s): brand, demo accounts, explain "guided idea, my implementation".
2. **Dashboard**: header shows merchant, short id, SANDBOX badge, user and role. Point at KPIs, risk distribution, activity feed.
3. **New payment 25 USD** → AUTHORIZED, score ≈ 0.03 APPROVE. **Retry with the same key** → "Replay detected": same payment, no double charge (idempotency).
4. **New payment 1500** → PENDING → open **Fraud review** (sign in as reviewer for the full story), show reasons, approve with a note, then open the assessment: reviewer identity + audit history.
5. **New payment 9000** → BLOCK, alert notification appears (toast + bell).
6. **Payment drawer → "Send it twice"** → PROCESSED then DUPLICATE (signed webhook + dedup).
7. **Reconciliation → Run**: matched / unmatched / discrepancy.
8. **Settings → Team**: change a role, then **Audit log** shows it. Mention Redis fallback: `docker compose stop redis` and everything still works.


