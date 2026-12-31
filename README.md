# Blinkut Flash Sale

Zero-oversell inventory for a festival spike. Java 21, Spring Boot 4, PostgreSQL, Redpanda, Redis.

| Folder | Holds |
|---|---|
| [backend](backend) | The Java services, contracts, deployment and load test. Run its commands from this folder. |
| [frontend](frontend) | The shopper website ([its README](frontend/README.md)), on the backend or on sample data. |

**Status:** the backend is complete. The live deployment runs on a laptop behind a temporary HTTPS
tunnel; see the [load test report](backend/load/report.md) and [TASKS.md](backend/TASKS.md). Design: [PLAN.md](backend/PLAN.md). Framework: [docs/FRAMEWORK.md](backend/docs/FRAMEWORK.md).
API descriptions (OpenAPI): [public](backend/contracts/openapi/public-api.yaml),
[website](backend/contracts/openapi/storefront-api.yaml),
[internal and operator](backend/contracts/openapi/internal-api.yaml).

## Architecture

```mermaid
flowchart LR
    client([Shopper]) --> gateway
    gateway --> inventory
    gateway --> checkout
    gateway --> catalog
    gateway --> storefront[storefront: website API]
    storefront -- reserve, pay --> inventory
    storefront --> checkout
    storefront -- stock --> catalog
    checkout -- confirm, release --> inventory
    checkout -- charge --> payment[payment mock]
    payment -- signed webhook --> checkout
    inventory --> db[(PostgreSQL + outbox)]
    checkout --> db
    db -- relay --> broker{{Redpanda}}
    broker --> catalog
    broker --> notification[notification worker]
    catalog --> view[(Redis read model)]
```

Inventory and checkout own their data and publish events through an outbox. The catalog is built only
from those events, so it keeps answering when inventory is slow or down.

## Run

Needs Java 21 and Docker.

```sh
cd backend
cp .env.example .env                  # database and Grafana passwords
cp config/application-local.example.yml config/application-local.yml   # application secrets
make test              # builds and runs all tests (starts throwaway containers)
make up                # starts infrastructure and services
make down
```

Each service has its settings in its own `application.yml`. `config/application-local.yml` adds the
secrets and local overrides for all of them. The developer commands (`make e2e`, `chaos`, `replay`,
`dlq`, `ask`) are Java, in the [tools](backend/tools) module.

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
(`blinkut.payment-mock.*` in `config/application-local.yml`). `make e2e` runs the whole buying flow
against the running stack.

If the store is sold out, a reserve that also sends `"location":{"latitude":..,"longitude":..}` gets
the nearest store within 25 km that has stock, named in `store_id`. Store locations are set with
`PUT /internal/stores/:storeId/location`. Store operators can see what needs restocking at
`GET /internal/stores/:storeId/restock-suggestions` on the catalog.

Clients use the gateway on port 8080, which shows a short welcome page at `/`. The other ports are bound to localhost for debugging.

| Service | Port | Endpoints |
|---|---|---|
| gateway | 8080 | all `/api/**` routes below |
| inventory-service | 8081 | `/api/cart/reserve`, `/api/eval/setup` |
| checkout-service | 8082 | `/api/checkout`, `/api/orders/:id`, `/api/payments/webhook` |
| payment-mock | internal | used by checkout |
| catalog-service | 8084 | `/api/stores/:storeId/products` |
| notification-worker | 8085 | consumes order events |
| storefront-service | 8087 | `/api/v1/**`, the website's products, baskets and orders |

The website buys through the same reserve and checkout APIs as any client, so the zero-oversell rules
apply to it too. `make shop-stock` puts its products on sale (needs eval mode).

## Under load

| Protection | Default | Setting |
|---|---|---|
| Rate limit per user (429 with `Retry-After`) | 10 per second, burst 20 | `blinkut.gateway.requests-per-second`, `burst` |
| Waiting room per product (429 with `X-Queue-Position`) | 200 admissions per second | `blinkut.admission.admissions-per-second` |
| Concurrent requests per backend | 200 | `blinkut.gateway.max-concurrent-per-backend` |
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
`blinkut.ops.gemini.api-key` in `config/application-local.yml`; without it you get the evidence only.
Log lines are sent to Google when a key is set. `blinkut.ops.time-zone` says how to read a time
written in the question. `blinkut.ops.gemini.models` lists the models to try in order, so a busy one
does not leave the question unanswered; the response says which model answered.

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

## Deploy and load test

[docs/DEPLOY.md](backend/docs/DEPLOY.md) puts the stack on one server behind HTTPS. `make load URL=...` runs
the k6 flash sale in [load/flash-sale.js](backend/load/flash-sale.js) and writes `load/report.md` with
requests per second, p95, error rate and oversell.

## Kubernetes

The chart in [deploy/helm/blinkut](backend/deploy/helm/blinkut) runs the services with PostgreSQL, Redis and
Redpanda, and autoscales the stateless ones. It does not include the observability tools or the ops
copilot. The service images must be available to the cluster (with k3s on Docker, build them there).

```sh
kubectl create namespace blinkut
kubectl -n blinkut create secret generic blinkut-secrets \
  --from-literal=POSTGRES_PASSWORD=... --from-literal=JWT_SECRET=... \
  --from-literal=PAYMENT_WEBHOOK_SECRET=...
helm install blinkut deploy/helm/blinkut -n blinkut \
  --set services.inventory-service.env.EVAL_MODE=true   # only for an evaluation
```

## Events

Schemas are in [contracts/schemas](backend/contracts/schemas). Topics are kept indefinitely, so the catalog
can be rebuilt from them. If Redis loses its data, run `make replay`.
