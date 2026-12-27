# Blinkut Flash Sale

Zero-oversell inventory for a festival spike. Java 21, Spring Boot 4, PostgreSQL, Redpanda, Redis.

**Status:** work in progress. The shared framework, gateway, inventory, checkout, mock payment,
catalog, notifications, spike protection, observability, the ops copilot and dead-letter replay are built; see
[TASKS.md](TASKS.md). Design: [PLAN.md](PLAN.md). Framework: [docs/FRAMEWORK.md](docs/FRAMEWORK.md).

## Run

Needs Java 21 and Docker.

```sh
cp .env.example .env   # then change the secrets
make test              # builds and runs all tests (starts throwaway containers)
make up                # starts infrastructure and services
make down
```

## Try it

```sh
curl -X POST localhost:8080/api/eval/setup -H 'Content-Type: application/json' \
  -d '{"store_id":"s1","product_id":"p1","stock":2,"users":1}'

curl -X POST localhost:8080/api/cart/reserve -H "Authorization: Bearer <token from above>" \
  -H 'Content-Type: application/json' -d '{"store_id":"s1","product_id":"p1","qty":1}'

curl -X POST localhost:8080/api/checkout -H "Authorization: Bearer <token>" \
  -H 'Idempotency-Key: my-key-1' -H 'Content-Type: application/json' \
  -d '{"reservation_id":"<id from reserve>"}'

curl localhost:8080/api/orders/<order id> -H "Authorization: Bearer <token>"
```

The mock payment provider answers after a short delay and fails some payments on purpose
(`PAYMENT_FAILURE_RATE` in `.env`). `make e2e` runs the whole buying flow against the running stack.

Clients use the gateway on port 8080. The other ports are bound to localhost for debugging.

| Service | Port | Endpoints |
|---|---|---|
| gateway | 8080 | all `/api/**` routes below |
| inventory-service | 8081 | `/api/cart/reserve`, `/api/eval/setup` |
| checkout-service | 8082 | `/api/checkout`, `/api/orders/:id`, `/api/payments/webhook` |
| payment-mock | internal | used by checkout |
| catalog-service | 8084 | `/api/stores/:storeId/products` |
| notification-worker | 8085 | consumes order events |

## Under load

| Protection | Default | Setting |
|---|---|---|
| Rate limit per user (429 with `Retry-After`) | 10 per second, burst 20 | `RATE_LIMIT_PER_SECOND`, `RATE_LIMIT_BURST` |
| Waiting room per product (429 with `X-Queue-Position`) | 200 admissions per second | `ADMISSIONS_PER_SECOND` |
| Concurrent requests per backend | 200 | `MAX_CONCURRENT_PER_BACKEND` |
| Catalog cache | 1s fresh, 5m if Redis fails | `blinkut.catalog.cache.*` |

## Observability

`make up` also starts these, on localhost only.

| Tool | Address | For |
|---|---|---|
| Grafana | localhost:3000 (user `admin`, password `GRAFANA_PASSWORD`) | dashboard and log search |
| Prometheus | localhost:9090 | metrics |
| Loki | localhost:3100 | logs |

The dashboard shows rate, errors and latency per service, refusals by error code, order states,
mismatched stock rows (oversell, which must stay 0), outbox lag, consumer lag and dead-letter
queues. To follow one request, paste its `X-Correlation-Id` response header, or an order ID, into
the log search box.

## Ops copilot

```sh
make ask Q="why did checkout errors spike at 20:03?" AT=2026-01-31T20:03:00+05:30
```

It looks at the metrics and logs around that time (`AT` defaults to now), and Gemini explains them,
calling the tools for more where needed. The response lists every tool result it used. Set
`LLM_API_KEY` in `.env`; without it you get the evidence only. Log lines are sent to Google when a
key is set. `OPS_TIME_ZONE` says how to read a time written in the question. `GEMINI_MODELS` lists
the models to try in order, so a busy one does not leave the question unanswered; the response says
which model answered.

The same tools are an MCP server (streamable HTTP) at `localhost:8086/internal/mcp`, with a service
token: `incident_overview`, `query_metrics`, `search_logs`, `order_timeline`.

## Failure and recovery

`make chaos` kills the notification worker and the catalog while orders are in flight, rewinds the
worker to its first event so that everything is delivered again, and restarts both. It passes only
if every order is notified exactly once and the catalog shows the right stock. Run it against the
local stack only.

A message that still fails after its retries is kept in `<topic>.dlq`. Once the cause is fixed:

```sh
make dlq T=ORDER_EVENTS          # what is waiting, and why
make dlq-replay T=ORDER_EVENTS   # send it to its topic again
```

`T` is `ORDER_EVENTS` or `INVENTORY_EVENTS`. A message that fails again returns to the queue.

## Events

Schemas are in [contracts/schemas](contracts/schemas). Topics are kept indefinitely, so the catalog
can be rebuilt from them. If Redis loses its data, run `make replay`.
