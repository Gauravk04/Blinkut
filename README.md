# Blinkut Flash Sale

Zero-oversell inventory for a festival spike. Java 21, Spring Boot 4, PostgreSQL, Redpanda, Redis.

**Status:** work in progress. The shared framework, inventory, checkout, mock payment, catalog and
notifications are built; see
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
curl -X POST localhost:8081/api/eval/setup -H 'Content-Type: application/json' \
  -d '{"store_id":"s1","product_id":"p1","stock":2,"users":1}'

curl -X POST localhost:8081/api/cart/reserve -H "Authorization: Bearer <token from above>" \
  -H 'Content-Type: application/json' -d '{"store_id":"s1","product_id":"p1","qty":1}'

curl -X POST localhost:8082/api/checkout -H "Authorization: Bearer <token>" \
  -H 'Idempotency-Key: my-key-1' -H 'Content-Type: application/json' \
  -d '{"reservation_id":"<id from reserve>"}'

curl localhost:8082/api/orders/<order id> -H "Authorization: Bearer <token>"
```

The mock payment provider answers after a short delay and fails some payments on purpose
(`PAYMENT_FAILURE_RATE` in `.env`). `make e2e` runs the whole buying flow against the running stack.

| Service | Port | Endpoints |
|---|---|---|
| inventory-service | 8081 | `/api/cart/reserve`, `/api/eval/setup` |
| checkout-service | 8082 | `/api/checkout`, `/api/orders/:id`, `/api/payments/webhook` |
| payment-mock | internal | used by checkout |
| catalog-service | 8084 | `/api/stores/:storeId/products` |
| notification-worker | internal | consumes order events |

One address for all routes arrives with the gateway (Phase 4).

## Events

Schemas are in [contracts/schemas](contracts/schemas). Topics are kept indefinitely, so the catalog
can be rebuilt from them. If Redis loses its data, run `make replay`.
