package com.blinkut.inventory.domain;

import static com.blinkut.inventory.domain.ReservationStatus.CONFIRMED;
import static com.blinkut.inventory.domain.ReservationStatus.EXPIRED;
import static com.blinkut.inventory.domain.ReservationStatus.HELD;
import static com.blinkut.inventory.domain.ReservationStatus.RELEASED;

import com.blinkut.common.data.StateTransitions;
import com.blinkut.common.events.OutboxPublisher;
import com.blinkut.common.events.Topic;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.contracts.inventory.InventoryEventType;
import com.blinkut.contracts.inventory.StockChanged;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The only place stock changes. Each method is one database transaction, including its event. */
@Service
public class ReservationService {
    private final StockRepository stock;
    private final ReservationRepository reservations;
    private final StateTransitions transitions;
    private final OutboxPublisher outbox;
    private final ReservationProperties properties;

    ReservationService(StockRepository stock, ReservationRepository reservations,
            StateTransitions transitions, OutboxPublisher outbox, ReservationProperties properties) {
        this.stock = stock;
        this.reservations = reservations;
        this.transitions = transitions;
        this.outbox = outbox;
        this.properties = properties;
    }

    @Transactional
    public Reservation reserve(StockKey key, String userId, int qty) {
        StockLevel level = stock.hold(key, qty).orElseThrow(() ->
                new ApiException(stock.exists(key) ? ErrorCode.SOLD_OUT : ErrorCode.NOT_FOUND));
        Reservation reservation = reservations.insert(UUID.randomUUID(), key, userId, qty, properties.ttl());
        publish(InventoryEventType.STOCK_RESERVED, reservation, level);
        return reservation;
    }

    /** True when the reservation is confirmed, including by an earlier call. */
    @Transactional
    public boolean confirm(UUID id) {
        return close(id, CONFIRMED, InventoryEventType.RESERVATION_CONFIRMED, stock::consume);
    }

    /** True when the reservation is released, including by an earlier call. */
    @Transactional
    public boolean release(UUID id) {
        return close(id, RELEASED, InventoryEventType.RESERVATION_RELEASED, stock::giveBack);
    }

    @Transactional
    public boolean expire(UUID id) {
        return close(id, EXPIRED, InventoryEventType.RESERVATION_EXPIRED, stock::giveBack);
    }

    public List<UUID> findExpired() {
        return reservations.findExpired(properties.expiryBatchSize());
    }

    /** Replaces the stock of one product in one store (used by the evaluation setup). */
    @Transactional
    public void seed(StockKey key, int onHand) {
        stock.lock(key); // blocks new holds until the old reservations are gone
        reservations.deleteFor(key);
        StockLevel level = stock.seed(key, onHand);
        outbox.publish(Topic.INVENTORY_EVENTS, key.productId(), key.productId(), InventoryEventType.STOCK_SEEDED,
                new StockChanged(key.storeId(), key.productId(), null, null, onHand,
                        level.available(), level.version()));
    }

    private boolean close(UUID id, ReservationStatus target, InventoryEventType event,
            BiFunction<StockKey, Integer, StockLevel> effect) {
        Reservation reservation = reservations.find(id)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
        // Only one of confirm, release and expiry can move it away from HELD.
        if (!transitions.move(ReservationTable.RESERVATION, id, HELD, target)) {
            return reservations.find(id).orElseThrow().status() == target;
        }
        publish(event, reservation, effect.apply(reservation.stock(), reservation.qty()));
        return true;
    }

    private void publish(InventoryEventType type, Reservation r, StockLevel level) {
        outbox.publish(Topic.INVENTORY_EVENTS, r.stock().productId(), r.id().toString(), type,
                new StockChanged(r.stock().storeId(), r.stock().productId(), r.id(), r.userId(), r.qty(),
                        level.available(), level.version()));
    }
}
