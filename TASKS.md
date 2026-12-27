# Build checklist

A phase is ticked only after its check passes. Design details are in [PLAN.md](PLAN.md).

## Phase 0: Setup
- [x] Docker (Colima) and k6 installed
- [x] Maven multi-module skeleton
- [x] Docker Compose: Postgres, Redis, Redpanda
- [x] Public GitHub repository and CI

## Phase 1: Framework and inventory (M1, M2)
- [x] common-web: errors, correlation ID, JWT, JSON logs
- [x] common-data: guarded state changes
- [x] common-events: event envelope and outbox writer
- [x] common-test: concurrency runner, no-string-matching rule
- [x] Outbox relay, consumer base classes, dead-letter queue
- [x] common-idempotency, signed payloads
- [x] Reserve, confirm, release, expiry
- [x] `POST /api/cart/reserve` and `POST /api/eval/setup`
- [x] Check: 1,000 concurrent reserves on 100 units give exactly 100 successes

## Phase 2: Checkout saga (M3)
- [x] `POST /api/checkout`, `GET /api/orders/:id`, `POST /api/payments/webhook`
- [x] payment-mock: delayed, signed, failing and duplicate webhooks
- [x] Timeouts and compensation
- [x] Check: success, failure, timeout, duplicate and late webhook tests

## Phase 3: Events (M4)
- [x] catalog-service read model and `GET /api/stores/:storeId/products`
- [x] notification-worker
- [x] Replay tool and event JSON Schemas
- [x] Check: read model updates within seconds and replay rebuilds it

## Phase 4: Spike protection (M5)
- [x] gateway: routing, rate limits, load shedding
- [x] inventory: waiting room and Redis sold-out filter
- [x] Catalog caching
- [x] Check: catalog stays up with inventory stopped

## Phase 5: Observability (M7)
- [x] RED and business metrics, Loki logs, Grafana dashboard
- [x] Check: one correlation ID traces an order across the services

## Phase 6: AI ops (M7)
- [x] MCP tools and ask endpoint
- [x] Check: the evidence for an injected inventory outage names the service that was down
- [x] Check with a real Gemini key: the answer traces the errors to inventory and quotes the log lines

## Phase 7: Resilience (G1, G2)
- [x] Kill-consumer chaos test
- [x] Dead-letter queue and replay tool
- [x] Check: consumers killed mid-sale and redelivered from the start, every order notified exactly once

## Phase 8: Deploy and load test (M6)
- [x] Deploy with HTTPS (a laptop behind a temporary Cloudflare tunnel, not a server)
- [x] k6 script and report

## Phase 9: Docs and bonus
- [x] OpenAPI, README, architecture diagram
- [x] Nearest store with stock
- [x] Restock suggestions
- [x] Helm chart on k3s
- [x] Check: every flow run on the Compose stack, one purchase on k3s
