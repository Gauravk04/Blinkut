# Blinkut Flash Sale

Zero-oversell inventory for a festival spike. Java 21, Spring Boot 4, PostgreSQL, Redpanda, Redis.

**Status:** work in progress. The shared framework and the inventory service are built; see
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
```
