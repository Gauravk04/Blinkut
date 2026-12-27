# The `common` framework

Spring Boot starter modules. Add the dependency and the beans configure themselves.

| Module | Provides | A service must |
|---|---|---|
| common-web | Uniform errors (`ApiException`, `ErrorCode`), correlation ID, JWT security, `TokenService`, `HmacSigner` | set `blinkut.security.jwt-secret`; list open endpoints in `blinkut.security.public-paths` |
| common-data | `StateTransitions.move(table, id, from, to)`; 429 with `Retry-After` when no database connection frees up | give the table `id`, `status`, `updated_at`; set a short `spring.datasource.hikari.connection-timeout` |
| common-events | `OutboxPublisher`, `OutboxRelay`, `EventConsumer`, `IdempotentConsumer`, retries and DLQ, topic creation, a pooled scheduler so that one `@Scheduled` job cannot delay another | add `classpath:db/framework/events` to `spring.flyway.locations` |
| common-idempotency | `IdempotencyExecutor.execute(scope, key, request, type, action)` | add `classpath:db/framework/idempotency` to `spring.flyway.locations` |
| common-test | Postgres and Redpanda containers, `Concurrently.run`, `CodingRules` | use with test scope |

Flyway versions `0.x` belong to the framework. Services start at `V1`.

Event types and payloads shared between services live in `contracts/event-contracts`.

## Permissions

[Permission.java](../common/common-web/src/main/java/com/blinkut/common/web/Permission.java) lists every
permission and the roles that hold it. Each API method names one:

```java
@RequiresPermission(Permission.CART_RESERVE)
@PostMapping("/api/cart/reserve")
```

| Permission | Role | Endpoints |
|---|---|---|
| `CATALOG_READ` | USER | `GET /api/stores/:storeId/products` |
| `CART_RESERVE` | USER | `POST /api/cart/reserve` |
| `CHECKOUT_CREATE` | USER | `POST /api/checkout` |
| `ORDER_READ` | USER | `GET /api/orders/:id` (own orders only) |
| `RESERVATION_MANAGE` | SERVICE | `/internal/reservations/:id/*` |
| `STORE_MANAGE` | SERVICE | `PUT /internal/stores/:storeId/location` |
| `RESTOCK_READ` | SERVICE | `GET /internal/stores/:storeId/restock-suggestions` |
| `PAYMENT_MANAGE` | SERVICE | `/internal/payments/*` |
| `CATALOG_REPLAY` | SERVICE | `POST /internal/catalog/replay` |
| `DEAD_LETTER_MANAGE` | SERVICE | `/internal/dead-letters` |
| `OPS_ASK` | SERVICE | `POST /api/ops/ask` |

`@PublicEndpoint` marks the two that need no token (payment webhook, evaluation setup); their paths are
also in `blinkut.security.public-paths`. An endpoint with neither annotation is refused with 403, and
`CodingRules.assertEveryEndpointDeclaresAccess` fails the build.

## Publish an event

```java
@Transactional // required: publish fails without a transaction
public void reserve(...) {
    // change the database, then
    outbox.publish(Topic.INVENTORY_EVENTS, productId, reservationId, InventoryEventType.STOCK_RESERVED, payload);
}
```

## Consume an event once

```java
@Component
class OrderNotifier extends IdempotentConsumer<OrderEventType, OrderChanged> {
    OrderNotifier(EventReader reader, ProcessedEvents processed) {
        super(reader, processed, "order-notifier", OrderEventType.class, OrderChanged.class);
    }

    @KafkaListener(topics = Topic.Names.ORDER_EVENTS, groupId = "order-notifier")
    void on(String message) {
        consume(message);
    }

    @Override
    protected void handle(EventEnvelope<OrderEventType, OrderChanged> event) {
        switch (event.type()) { /* enum cases, no string matching */ }
    }
}
```

A service without a database, such as the catalog, excludes `DataSourceAutoConfiguration` and gets
only the broker side: the event reader, retries, DLQ and topics.

A message that cannot be read goes to `<topic>.dlq` at once; one that fails to process is retried first.

## Manage dead letters

Name the topics a service consumes, and it gets the two endpoints:

```yaml
blinkut:
  events:
    dead-letter-topics: ORDER_EVENTS
```

`GET /internal/dead-letters?topic=&limit=` lists what has not been replayed;
`POST /internal/dead-letters/replay` sends it to the topic again. Only the error's type is shown,
because its message could quote personal data. Replay goes to every group that reads the topic, so
all of them must tolerate repeats.

## Delivery guarantees

- At least once from outbox to broker. Consumers remove repeats.
- One relay per service is active, so events keep their order. After a failed send, a few later
  events can arrive before the retried one; read models therefore also check the stock `version`.
