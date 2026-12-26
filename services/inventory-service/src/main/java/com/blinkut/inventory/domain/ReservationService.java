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
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

/** The only place stock changes. Each method is one database transaction, including its event. */
@Service
public class ReservationService {
    private final StockRepository stock;
    private final ReservationRepository reservations;
    private final StateTransitions transitions;
    private final OutboxPublisher outbox;
    private final ReservationProperties properties;
    private final ApplicationEventPublisher events;

    ReservationService(StockRepository stock, ReservationRepository reservations,
            StateTransitions transitions, OutboxPublisher outbox, ReservationProperties properties,
            ApplicationEventPublisher events) {
        this.events = events;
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

    /** Keeps the hold alive for at least this long, so it does not expire during payment. */
    @Transactional
    public Reservation holdForCheckout(UUID id, String userId, Duration atLeast) {
        return reservations.extend(id, userId, atLeast).orElseThrow(() -> {
            boolean owned = reservations.find(id).filter(r -> Objects.equals(r.userId(), userId)).isPresent();
            return new ApiException(owned ? ErrorCode.INVALID_STATE : ErrorCode.NOT_FOUND);
        });
    }

    /**
     * True when the reservation is confirmed, including by an earlier call. A hold that has already
     * expired is still confirmed if unheld stock remains; false means the buyer must be refunded.
     */
    @Transactional
    public boolean confirm(UUID id) {
        if (close(id, CONFIRMED, InventoryEventType.RESERVATION_CONFIRMED, stock::consume)) {
            return true;
        }
        return confirmExpired(id);
    }

    private boolean confirmExpired(UUID id) {
        if (!transitions.move(ReservationTable.RESERVATION, id, EXPIRED, CONFIRMED)) {
            return false;
        }
        Reservation reservation = reservations.find(id).orElseThrow();
        Optional<StockLevel> level = stock.sell(reservation.stock(), reservation.qty());
        if (level.isEmpty()) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return false;
        }
        publish(InventoryEventType.RESERVATION_CONFIRMED, reservation, level.get());
        return true;
    }

    /** True when the reservation is released, including by an earlier call. */
    @Transactional
    public boolean release(UUID id) {
        boolean released = close(id, RELEASED, InventoryEventType.RESERVATION_RELEASED, stock::giveBack);
        if (released) {
            events.publishEvent(new StockReturned(reservations.find(id).orElseThrow().stock()));
        }
        return released;
    }

    @Transactional
    public boolean expire(UUID id) {
        if (!reservations.markExpired(id)) {
            return false;
        }
        Reservation reservation = reservations.find(id).orElseThrow();
        publish(InventoryEventType.RESERVATION_EXPIRED, reservation,
                stock.giveBack(reservation.stock(), reservation.qty()));
        events.publishEvent(new StockReturned(reservation.stock()));
        return true;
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
        events.publishEvent(new StockReturned(key));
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
