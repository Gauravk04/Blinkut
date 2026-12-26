package com.blinkut.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.blinkut.common.test.Concurrently;
import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.test.RedisTestConfiguration;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.inventory.domain.Reservation;
import com.blinkut.inventory.domain.StockMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import com.blinkut.inventory.domain.ReservationService;
import com.blinkut.inventory.domain.StockKey;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.reservation.expiry-interval=1h"})
@Import({PostgresTestConfiguration.class, RedisTestConfiguration.class})
class ReservationServiceTest {
    @Autowired ReservationService service;
    @Autowired JdbcClient jdbc;
    @Autowired MeterRegistry meters;

    @Test
    void reportsStockThatDisagreesWithItsReservations() {
        StockKey key = seeded(5);
        service.reserve(key, "u1", 2);
        assertThat(mismatched()).isZero();

        setReserved(key, 3);
        assertThat(mismatched()).isEqualTo(1);
        setReserved(key, 2);
    }

    private double mismatched() {
        return meters.get(StockMetrics.MISMATCHED).gauge().value();
    }

    private void setReserved(StockKey key, int reserved) {
        jdbc.sql("UPDATE stock SET reserved = :reserved WHERE store_id = :store AND product_id = :product")
                .param("reserved", reserved)
                .param("store", key.storeId())
                .param("product", key.productId())
                .update();
    }

    @Test
    void neverOversellsUnderConcurrency() {
        StockKey key = seeded(100);

        var outcomes = Concurrently.run(1_000, i -> () -> {
            try {
                service.reserve(key, "user-" + i, 1);
                return true;
            } catch (ApiException e) {
                assertThat(e.code()).isEqualTo(ErrorCode.SOLD_OUT);
                return false;
            }
        });

        assertThat(outcomes).filteredOn(won -> won).hasSize(100);
        assertThat(reserved(key)).isEqualTo(100);
        assertThat(events(key)).isEqualTo(101); // the seed and one per successful hold
    }

    @Test
    void confirmTakesStockOffTheShelfOnlyOnce() {
        StockKey key = seeded(5);
        Reservation r = service.reserve(key, "u1", 2);

        assertThat(service.confirm(r.id())).isTrue();
        assertThat(service.confirm(r.id())).isTrue();
        assertThat(service.release(r.id())).isFalse();

        assertThat(onHand(key)).isEqualTo(3);
        assertThat(reserved(key)).isZero();
    }

    @Test
    void releaseReturnsStock() {
        StockKey key = seeded(1);
        Reservation r = service.reserve(key, "u1", 1);

        assertThat(service.release(r.id())).isTrue();
        assertThat(service.release(r.id())).isTrue();

        assertThat(reserved(key)).isZero();
        assertThat(service.reserve(key, "u2", 1)).isNotNull();
    }

    @Test
    void onlyOneOfConfirmAndReleaseWins() {
        StockKey key = seeded(50);
        for (int i = 0; i < 50; i++) {
            UUID id = service.reserve(key, "u", 1).id();
            var results = Concurrently.run(2, n -> () -> n == 0 ? service.confirm(id) : service.release(id));
            assertThat(results).containsExactlyInAnyOrder(true, false);
        }
        assertThat(reserved(key)).isZero();
    }

    @Test
    void unknownProductIsNotFound() {
        assertThatThrownBy(() -> service.reserve(new StockKey("nowhere", "nothing"), "u", 1))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    private StockKey seeded(int quantity) {
        var key = new StockKey("store-1", "product-" + UUID.randomUUID());
        service.seed(key, quantity);
        return key;
    }

    private int reserved(StockKey key) {
        return column("reserved", key);
    }

    private int onHand(StockKey key) {
        return column("on_hand", key);
    }

    private int column(String name, StockKey key) {
        return jdbc.sql("SELECT " + name + " FROM stock WHERE product_id = :p")
                .param("p", key.productId()).query(Integer.class).single();
    }

    private int events(StockKey key) {
        return jdbc.sql("SELECT count(*) FROM outbox WHERE msg_key = :p")
                .param("p", key.productId()).query(Integer.class).single();
    }
}
