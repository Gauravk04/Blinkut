package com.blinkut.storefront.shop;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.contracts.order.OrderStatus;
import com.blinkut.storefront.StorefrontProperties;
import com.blinkut.storefront.client.Backend;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Buys a basket: holds every line's stock first, so that nothing is paid for unless all of it is
 * there, then checks each line out. Progress is saved after every step, and every step is safe to
 * repeat, so a retry with the same key carries on where the last attempt stopped.
 */
@Service
public class OrderService {
    private final OrderRepository orders;
    private final BasketService baskets;
    private final Backend backend;
    private final StorefrontProperties properties;

    OrderService(OrderRepository orders, BasketService baskets, Backend backend, StorefrontProperties properties) {
        this.orders = orders;
        this.baskets = baskets;
        this.backend = backend;
        this.properties = properties;
    }

    /** Places the basket's order once per key. */
    public Order place(String userId, UUID basketId, String addressId, String key) {
        var earlier = orders.findByKey(userId, key);
        if (earlier.isPresent()) {
            var order = earlier.get();
            if (!order.basketId().equals(basketId)) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_MISMATCH);
            }
            if (!order.submitted()) {
                if (!orders.takeLease(order.id(), properties.placingLease())) {
                    throw beingPlaced();
                }
                submit(userId, order.id(), basketId);
            }
            return view(userId, order.id());
        }
        List<BasketService.Item> items = baskets.items(userId, basketId);
        if (items.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Your basket is empty.");
        }
        UUID id = orders.claim(userId, key, basketId, addressId, items, properties.placingLease())
                .orElseThrow(OrderService::beingPlaced);
        submit(userId, id, basketId);
        return view(userId, id);
    }

    public Order get(String userId, UUID id) {
        if (!orders.belongsTo(id, userId)) {
            throw new ApiException(ErrorCode.NOT_FOUND); // others' orders look absent
        }
        return view(userId, id);
    }

    private void submit(String userId, UUID orderId, UUID basketId) {
        try {
            reserveAll(userId, orderId);
            checkOutAll(userId, orderId);
            orders.submitted(orderId);
            baskets.delete(basketId);
        } catch (ApiException e) {
            orders.endLease(orderId); // the shopper may try again at once
            throw e;
        }
    }

    private void reserveAll(String userId, UUID orderId) {
        var held = new ArrayList<UUID>();
        for (var line : orders.lines(orderId)) {
            if (line.reservationId() != null) {
                held.add(line.reservationId());
                continue;
            }
            try {
                UUID reservation = backend.reserve(userId, line.productId(), line.quantity());
                orders.reserved(orderId, line.productId(), reservation);
                held.add(reservation);
            } catch (ApiException e) {
                orders.abandon(orderId); // first, so a failed release cannot leave a half-held order
                held.forEach(backend::release);
                if (e.code() == ErrorCode.SOLD_OUT || e.code() == ErrorCode.NOT_FOUND) {
                    throw new ApiException(ErrorCode.SOLD_OUT,
                            line.name() + " just sold out, so nothing was ordered.");
                }
                throw e;
            }
        }
    }

    private void checkOutAll(String userId, UUID orderId) {
        for (var line : orders.lines(orderId)) {
            if (line.checkoutOrderId() != null || line.failed()) {
                continue;
            }
            try {
                backend.setPrice(line.productId(), line.unitPrice());
                UUID checkoutOrder = backend.checkout(userId, orderId + ":" + line.productId(), line.reservationId());
                orders.checkedOut(orderId, line.productId(), checkoutOrder);
            } catch (ApiException e) {
                // A hold that is gone cannot be bought; anything else may work on the next try.
                if (e.code() != ErrorCode.SOLD_OUT && e.code() != ErrorCode.NOT_FOUND) {
                    throw e;
                }
                orders.failed(orderId, line.productId());
            }
        }
    }

    /** One answer for the whole order, from how each line's payment is going. */
    private Order view(String userId, UUID orderId) {
        var lost = new ArrayList<OrderRepository.Line>();
        boolean isWaiting = false;
        boolean isRefunding = false;
        long total = 0;
        List<OrderRepository.Line> lines = orders.lines(orderId);
        for (var line : lines) {
            if (line.failed()) {
                lost.add(line);
                continue;
            }
            // A line not yet checked out is still waiting.
            OrderStatus status = line.checkoutOrderId() == null
                    ? OrderStatus.PENDING_PAYMENT
                    : backend.status(userId, line.checkoutOrderId());
            switch (status) {
                case PENDING_PAYMENT, CONFIRMING, CANCELLING, REFUNDING -> isWaiting = true;
                case CONFIRMED -> { }
                case CANCELLED -> lost.add(line);
                case REFUNDED -> {
                    lost.add(line);
                    isRefunding = true;
                }
            }
            if (status != OrderStatus.CANCELLED && status != OrderStatus.REFUNDED) {
                total += line.unitPrice() * line.quantity();
            }
        }
        int minutes = properties.deliveryMinutes();
        if (isWaiting) {
            return new Order(orderId, Order.Status.PLACED, total, minutes, "Order placed",
                    "Waiting for your payment to go through.", true, false);
        }
        if (lost.size() == lines.size()) {
            return new Order(orderId, Order.Status.CANCELLED, 0, minutes, "Order not placed",
                    isRefunding ? "We could not fill your order, so your money is being returned."
                            : "We could not complete your payment, so you were not charged.", false, true);
        }
        String message = lost.isEmpty()
                ? "Payment received. We are packing your order."
                : "Payment failed for " + lost.stream().map(OrderRepository.Line::name).collect(Collectors.joining(", "))
                        + ", so you were not charged for it. The rest is being packed.";
        return new Order(orderId, Order.Status.PACKED, total, minutes, "Order placed", message, true, true);
    }

    private static ApiException beingPlaced() {
        return new ApiException(ErrorCode.INVALID_STATE, "Your order is already being placed. Wait a moment.");
    }
}
