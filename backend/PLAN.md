# Blinkut Flash Sale: Project Plan

## 1. Language and stack

The brief does not require a language. **Use Java 21 with Spring Boot.**

| Option | Verdict | Reason |
|---|---|---|
| Java + Spring Boot | **Chosen** | Virtual threads handle many concurrent requests; mature Kafka, transaction, security and metrics support |
| Python + Django | Not chosen | Workable, but 3,000+ req/s needs more processes and tuning, and Kafka consumers and schedulers need extra pieces (Celery or custom workers) |
| Java + Dropwizard | Not chosen | Fast and simple, but Kafka, gateway and security need more hand wiring |

| Concern | Choice |
|---|---|
| Framework | Spring Boot 4.x (confirm the exact version at start), Maven multi-module with wrapper |
| Database | PostgreSQL, one schema and DB user per service, Flyway migrations |
| Broker | Redpanda (Kafka API, single binary, low memory) |
| Cache, read model, rate limits | Redis |
| Gateway | Spring Cloud Gateway |
| Metrics, logs, dashboard | Micrometer, Prometheus, Loki, Grafana |
| Tests | JUnit, Testcontainers, k6 |
| Deployment | Docker Compose on one VM; Helm on k3s as bonus |

## 2. Architecture

```
Client -> Gateway (auth, rate limit, load shedding, correlation ID)
            |-> catalog-service    -> Redis read model   <- Kafka
            |-> inventory-service  -> Postgres + outbox  -> Kafka
            |-> checkout-service   -> Postgres + outbox  -> Kafka
                                   -> payment-mock -> signed webhook -> checkout
Kafka -> notification-worker
Prometheus + Loki -> Grafana, ops-copilot (MCP server + ask endpoint)
```

| Service | Owns |
|---|---|
| gateway | Routing, JWT check, rate limits, load shedding |
| catalog-service | `GET /api/stores/:storeId/products`, read model, caching |
| inventory-service | Stock and reservations, `POST /api/cart/reserve`, waiting room, sold-out filter, TTL expiry, eval setup |
| checkout-service | `POST /api/checkout`, `GET /api/orders/:id`, payment webhook, saga |
| notification-worker | Order notifications from events (logged/stored mock) |
| payment-mock | Delayed, signed, sometimes failing or duplicated webhooks |
| ops-copilot | Answers questions from logs and metrics |

### 2.1 Reusable framework (`blinkut-common`)

We build a small internal framework on top of Spring Boot: shared starter modules that each service adds as a dependency and configures through properties.

```
blinkut/
  common/
    common-web/            errors, correlation ID, JWT, signed payloads
    common-data/           guarded state changes
    common-events/         event envelope, outbox, consumers, DLQ
    common-idempotency/    idempotent execution
    common-test/           Testcontainers base classes, concurrency helper
  services/                gateway, catalog, inventory, checkout, notification, payment-mock, ops-copilot
  contracts/               shared event types (Java), OpenAPI files, event JSON Schemas
  load/  deploy/  docs/
```

| Generic component | Signature | Used by |
|---|---|---|
| Publish an event through the outbox | `publish(Topic topic, String key, String aggregateId, E type, T payload)` | inventory, checkout |
| Relay the outbox to the broker | `OutboxRelay` (runs by itself) | inventory, checkout |
| Consume, with retry and DLQ | `EventConsumer<E, T>`, `IdempotentConsumer<E, T>` | catalog, checkout, notification |
| Event envelope | `EventEnvelope<E, T>` | all event producers and consumers |
| Run a request once per key | `R execute(String scope, String key, Object request, Class<R> type, Supplier<R> action)` | checkout, webhook |
| Guarded state change | `boolean move(StateTable table, UUID id, S from, S to)` | reservations, orders |
| Signed payloads | `String sign(byte[] body, Instant at)`, `boolean verify(byte[] body, String header)` | checkout, payment-mock |
| Uniform errors | `ApiException(ErrorCode code)`, one JSON error body, `Retry-After` | all HTTP services |

Rate limiting stays inside the gateway, its only user. Usage examples: [docs/FRAMEWORK.md](docs/FRAMEWORK.md).

Rules that keep it reusable:

- `OutboxPublisher` must be called inside a database transaction, and fails if it is not. This is what prevents dual writes.
- No business logic in `common`: nothing there knows about stock, orders or payments.
- Services never call each other's classes or read each other's tables.
- Code moves into `common` only when at least two services need it.
- Every component has its own tests, so services do not re-test it.

### 2.2 Coding rule: no string matching

- No logic branches on comparing text (`equals("...")`, `contains`, `startsWith`, regex).
- Statuses, event types, error codes, roles and topics are enums or sealed types. JSON and database values are converted to them at the boundary, and unknown values are rejected there.
- Errors are identified by exception class or database error code, never by message text.
- Routes and configuration names are declared once as constants or typed properties.
- A build check fails on string comparisons in production code.

## 3. Core design

### 3.1 Zero oversell (M2, 20 points)

The database is the only authority. Reserving is one atomic conditional update:

```sql
UPDATE stock SET reserved = reserved + :qty, version = version + 1
 WHERE store_id = :s AND product_id = :p AND on_hand - reserved >= :qty;
-- 0 rows updated = sold out = 409
```

- A `CHECK (reserved >= 0 AND reserved <= on_hand)` constraint is the safety net.
- The reservation row and outbox row are written in the same transaction.
- A Redis sold-out marker in front rejects requests cheaply. It is only a filter and can never approve a sale. It is cleared when stock returns and expires after 1 second, so a missed clear repairs itself.
- Reservation states: `HELD -> CONFIRMED | RELEASED | EXPIRED`. Every transition is `UPDATE ... WHERE status = 'HELD'`, so only one of confirm, release or expiry can win.
- An expiry job releases timed-out holds; the guarded transition makes it safe on several instances.

### 3.2 Checkout saga (M3)

Orchestrated by checkout-service, with its state stored in the database.

```
PENDING_PAYMENT -> (payment ok) CONFIRMING -> CONFIRMED
PENDING_PAYMENT -> (failed / timeout) CANCELLING -> CANCELLED: stock released, pending charge voided
CONFIRMING      -> (hold expired) sell from free stock, else REFUNDING -> REFUNDED
CANCELLED       -> (payment succeeds late) REFUNDING -> REFUNDED
```

Checkout extends the reservation to cover the payment window. If a webhook is lost, the timeout step asks the payment provider before cancelling.

Webhook body (signed with `X-Signature: t=<seconds>,v1=<hex HMAC-SHA256(secret, "<t>.<raw body>")>`):

```json
{"event_id": "...", "type": "PAYMENT_SUCCEEDED", "order_id": "...", "amount": 10000}
```

`type` is `PAYMENT_SUCCEEDED` or `PAYMENT_FAILED`; `amount` is in paise and checked when present. Until the catalog holds prices, every unit costs a flat 10000 paise (`blinkut.checkout.unit-price`).

- `Idempotency-Key`: unique per user; stores a request hash and the response. Same key and same body returns the same order; same key with a different body returns 422.
- One order per reservation (unique constraint), so no double confirm.
- The payment provider is called with the order ID as its idempotency key, so no double charge.
- Webhook: verify HMAC over the raw body with a constant-time compare, reject old timestamps, deduplicate by event ID, ignore late or out-of-order events.
- A timeout job finds stuck sagas and compensates.
- **Hardest race:** payment succeeds just as the reservation expires. Handled by the last line of the state diagram.

### 3.3 Events, outbox and replay (M4)

| Topic | Events | Key |
|---|---|---|
| `inventory.events` | STOCK_SEEDED, STOCK_RESERVED, RESERVATION_CONFIRMED, RESERVATION_RELEASED, RESERVATION_EXPIRED | product_id |
| `order.events` | ORDER_CREATED, ORDER_CONFIRMED, ORDER_CANCELLED, ORDER_REFUNDED | order_id |
| `payment.events` | PAYMENT_SUCCEEDED, PAYMENT_FAILED | order_id |
| `*.dlq` | Failed messages with the error | original |

- Envelope: `event_id, type, schema_version, occurred_at, correlation_id, aggregate_id, payload`. Each schema is a JSON Schema file in the repo.
- Services never write to the database and the broker separately. A relay publishes outbox rows in order; one relay is active at a time, to preserve ordering.
- Consumers record processed `event_id`s, so duplicates do nothing.
- Stock events carry the current quantity and a version. The read model ignores older versions, so redelivery and replay are safe.
- Replay: a tool rebuilds the read model from the beginning of the topic.

### 3.4 Spike protection and caching (M5)

- Token bucket rate limits in Redis, **per user** (not per IP, because a load test comes from few IPs). Over the limit returns 429 with `Retry-After`.
- Waiting room for flash products, in inventory because it already reads the product from each request: 200 admissions per second per product, first come first served, with `X-Queue-Position` on the 429. It activates only under load, so direct calls to `reserve` still follow the contract.
- Backpressure: the gateway caps concurrent requests per backend and times out slow ones; inventory sheds with 429 when it cannot get a database connection in time.
- If Redis is down, the limits, waiting room and filter let requests through: the database still prevents oversell.
- Catalog never calls inventory synchronously. It serves from Redis with a 1 second in-process cache, refreshed by events, and serves the last value for up to 5 minutes if Redis fails.

### 3.5 Observability and AI ops (M7)

- JSON logs with `correlation_id` passed through HTTP headers, the outbox and Kafka headers.
- RED metrics per service, plus mismatched stock rows (oversell, always 0), refusals and errors by code, saga states, outbox lag, consumer lag and DLQ size. The last two come from the broker's offsets.
- Grafana Alloy ships container logs to Loki. The Grafana dashboard is stored as code.
- ops-copilot exposes MCP tools (`incident_overview`, `query_metrics`, `search_logs`, `order_timeline`) at `/internal/mcp` and `POST /api/ops/ask` for "why did checkout errors spike at 20:03?". Both need a service token. The response carries every tool result behind the answer, so it can be checked. Gemini writes the explanation; without a key the evidence is returned alone.
- It is an operator tool, so the public gateway does not route to it.

### 3.6 Contract and test hooks

- `POST /api/eval/setup` works only when `EVAL_MODE=true`. It resets that store and product (database, Redis filter, read model) and returns users with JWTs.
- All paths, field names and status codes are used exactly as in the brief.
- Webhook secret comes from configuration (`whsec_aiopen_r2_test` on the deployment).

## 4. Build phases

Each phase ends with a check that must pass before the next one starts.

| Phase | Work | Done when |
|---|---|---|
| 0. Setup | Install Docker, k6; public GitHub repo; service and `common` modules (2.1); Compose for Postgres, Redis, Redpanda | All services start and report healthy |
| 1. Inventory | Schema, reserve/confirm/release, expiry, eval setup, JWT | 1,000 concurrent reserves on 100 units give exactly 100 successes |
| 2. Checkout saga | Orders, idempotency, payment-mock, webhook, timeouts | Success, failure, timeout, duplicate and late webhook tests pass |
| 3. Events | Outbox, relay, consumers, catalog read model, notification, replay | Read model updates within seconds; rebuild by replay matches |
| 4. Spike protection | Gateway, limits, waiting room, shedding, caching | Catalog stays up with inventory stopped; 429 carries `Retry-After` |
| 5. Observability | Logs, metrics, dashboard | One correlation ID traces an order across all services |
| 6. AI ops | MCP tools and ask endpoint | Correctly explains an error spike we inject on purpose |
| 7. Resilience | Kill-consumer chaos test (G1), DLQ and replay tool (G2) | No lost or double-applied events after restart |
| 8. Deploy and load test | VM, HTTPS, k6 from a separate machine | Report shows req/s, p95, error rate, oversell 0 |
| 9. Docs and bonus | OpenAPI, event schemas, README, bonuses | Fresh clone runs with one command |

Deploy a first version after phase 2, not only at the end, so deployment problems show early.

## 5. Requirement coverage

| Requirement | Points | Phase | Evidence |
|---|---|---|---|
| M1 Architecture, contracts, auth | 10 | 0-3, 9 | OpenAPI files, event schemas, diagram |
| M2 Inventory | 20 | 1 | Concurrency test |
| M3 Saga and idempotency | 15 | 2 | Failure scenario tests |
| M4 Outbox and consumers | 15 | 3 | Duplicate and replay tests |
| M5 Spike protection | 10 | 4 | Degradation test |
| M6 Load test | 10 | 8 | Script and report in repo |
| M7 Observability and AI ops | 10 | 5, 6 | Dashboard, copilot demo |
| Engineering | 10 | all | README, tests, CI, live deployment |
| G1, G2 | listed as good to have | 7 | Chaos test, DLQ tool |
| Bonus | +30 | 9 | Live on deployment |

## 6. Bonus features, in order

1. **Nearest store with stock:** store coordinates and distance ordering. Only when the client opts in (for example by sending a location), so a sold-out store still returns 409 by default.
2. **Restock suggestions:** sales velocity from `order.events`, giving minutes until stock-out and a suggested quantity.
3. **Helm chart on k3s:** with autoscaling for the stateless services.
4. Optional extras: live stock updates over SSE, a small demo page showing the sale and waiting room, automatic anomaly alerts from the copilot.

## 7. Scalability: what breaks first at 10x

| Order | Bottleneck | Response |
|---|---|---|
| 1 | Row lock on one hot stock row | Split stock into several buckets per store and product; reserve from any bucket |
| 2 | Database connections and write rate | PgBouncer, then shard inventory by store_id |
| 3 | Gateway and read traffic | More replicas, CDN or edge cache for catalog |
| 4 | Outbox relay | Change data capture (Debezium) or one relay per partition |
| 5 | Consumer lag, Redis hot keys | More partitions and consumers, Redis Cluster, local caches |
| 6 | Single region and single VM | Multi-node cluster, replicated database, broker with 3 nodes |

Stateless services scale by adding replicas. Flash traffic can be planned for: scale out before 8 PM and warm the caches.

## 8. Walkthrough answers to be ready for

- **Consistency model:** strong consistency for stock and orders inside each service; eventual consistency (seconds) for the catalog. The app may briefly show stock that `reserve` then rejects.
- **Hardest race:** payment versus expiry (3.2). Update this with what actually happens during the build.
- **Why this broker:** Kafka API gives per-key ordering, consumer groups and replay; Redpanda is lighter to run.
- **What breaks first at 10x:** the hot stock row (section 7). Confirm with load test results.

## 9. Risks and open questions

- The brief gives the webhook **signature** but not the **body format**, and does not say whether the graders' tests send webhooks themselves. Check the portal for more detail.
- The mock's failure rate on the deployment should be low and configurable, so graders' orders can reach `CONFIRMED`.
- One VM is a single point of failure and limits load test numbers. Report the hardware with the results.
