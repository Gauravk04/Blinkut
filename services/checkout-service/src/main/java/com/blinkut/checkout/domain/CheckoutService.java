package com.blinkut.checkout.domain;

import com.blinkut.checkout.client.InventoryClient;
import com.blinkut.common.idempotency.IdempotencyExecutor;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class CheckoutService {
    private record Request(UUID reservationId) {}

    private record Ref(UUID orderId) {}

    private final IdempotencyExecutor idempotency;
    private final InventoryClient inventory;
    private final OrderRepository orders;
    private final OrderService orderService;
    private final CheckoutProperties properties;

    CheckoutService(IdempotencyExecutor idempotency, InventoryClient inventory, OrderRepository orders,
            OrderService orderService, CheckoutProperties properties) {
        this.idempotency = idempotency;
        this.inventory = inventory;
        this.orders = orders;
        this.orderService = orderService;
        this.properties = properties;
    }

    public Order checkout(String userId, String idempotencyKey, UUID reservationId) {
        String scope = "checkout:" + userId; // one user's keys never collide with another's
        var request = new Request(reservationId);
        Optional<Ref> earlier = idempotency.find(scope, idempotencyKey, request, Ref.class);
        if (earlier.isPresent()) {
            return load(earlier.get().orderId());
        }

        // The remote call happens outside the database transaction below.
        InventoryClient.Hold hold = orders.findByReservation(reservationId).isPresent()
                ? null
                : hold(userId, reservationId);

        Ref ref = idempotency.execute(scope, idempotencyKey, request, Ref.class, () -> {
            Order order = hold == null
                    ? orders.findByReservation(reservationId).orElseThrow()
                    : orderService.create(reservationId, userId, hold.storeId(), hold.productId(), hold.qty());
            if (!Objects.equals(order.userId(), userId)) {
                throw new ApiException(ErrorCode.NOT_FOUND);
            }
            return new Ref(order.id());
        });
        return load(ref.orderId());
    }

    /** Null when a concurrent request created the order meanwhile. */
    private InventoryClient.Hold hold(String userId, UUID reservationId) {
        try {
            return inventory.hold(reservationId, userId,
                    properties.paymentTimeout().plus(properties.holdMargin()));
        } catch (ApiException e) {
            if (orders.findByReservation(reservationId).isPresent()) {
                return null;
            }
            throw e;
        }
    }

    private Order load(UUID id) {
        return orders.find(id).orElseThrow();
    }
}
