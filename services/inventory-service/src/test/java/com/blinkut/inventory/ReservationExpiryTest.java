package com.blinkut.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.test.RedisTestConfiguration;
import com.blinkut.inventory.domain.ReservationRepository;
import com.blinkut.inventory.domain.ReservationService;
import com.blinkut.inventory.domain.ReservationStatus;
import com.blinkut.inventory.domain.StockKey;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.reservation.ttl=200ms",
        "blinkut.reservation.expiry-interval=100ms"})
@Import({PostgresTestConfiguration.class, RedisTestConfiguration.class})
class ReservationExpiryTest {
    @Autowired ReservationService service;
    @Autowired ReservationRepository reservations;

    @Test
    void expiredHoldIsReturnedToStock() throws InterruptedException {
        var key = new StockKey("store-1", "expiring");
        service.seed(key, 1);
        UUID id = service.reserve(key, "u1", 1).id();

        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (reservations.find(id).orElseThrow().status() == ReservationStatus.HELD
                && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }

        assertThat(reservations.find(id).orElseThrow().status()).isEqualTo(ReservationStatus.EXPIRED);
        assertThat(service.reserve(key, "u2", 1)).isNotNull(); // the unit is back on sale
        assertThat(service.confirm(id)).isFalse(); // so the old hold can no longer be confirmed
    }
}
