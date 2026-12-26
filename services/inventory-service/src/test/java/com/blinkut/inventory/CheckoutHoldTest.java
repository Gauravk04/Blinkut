package com.blinkut.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.blinkut.common.test.PostgresTestConfiguration;
import com.blinkut.common.test.RedisTestConfiguration;
import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.inventory.domain.ReservationService;
import com.blinkut.inventory.domain.StockKey;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(properties = {
        "blinkut.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long",
        "blinkut.reservation.ttl=300ms",
        "blinkut.reservation.expiry-interval=1h"})
@Import({PostgresTestConfiguration.class, RedisTestConfiguration.class})
class CheckoutHoldTest {
    @Autowired ReservationService service;

    @Test
    void extendedHoldIsNotExpired() throws InterruptedException {
        var key = seeded(1);
        UUID id = service.reserve(key, "u1", 1).id();
        service.holdForCheckout(id, "u1", Duration.ofMinutes(1));
        Thread.sleep(400);

        assertThat(service.expire(id)).isFalse();
        assertThat(service.confirm(id)).isTrue();
    }

    @Test
    void anotherUserCannotHoldIt() {
        var key = seeded(1);
        UUID id = service.reserve(key, "u1", 1).id();

        assertThatThrownBy(() -> service.holdForCheckout(id, "u2", Duration.ofMinutes(1)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void latePaymentStillGetsTheItemWhenStockRemains() throws InterruptedException {
        var key = seeded(1);
        UUID id = service.reserve(key, "u1", 1).id();
        Thread.sleep(400);
        assertThat(service.expire(id)).isTrue();

        assertThat(service.confirm(id)).isTrue();
        assertThat(service.confirm(id)).isTrue();
        assertThatThrownBy(() -> service.reserve(key, "u2", 1)).isInstanceOf(ApiException.class);
    }

    @Test
    void latePaymentIsRefusedWhenSomeoneElseHasTheItem() throws InterruptedException {
        var key = seeded(1);
        UUID id = service.reserve(key, "u1", 1).id();
        Thread.sleep(400);
        service.expire(id);
        UUID other = service.reserve(key, "u2", 1).id();

        assertThat(service.confirm(id)).isFalse();
        assertThat(service.confirm(other)).isTrue();
    }

    private StockKey seeded(int quantity) {
        var key = new StockKey("store-1", "product-" + UUID.randomUUID());
        service.seed(key, quantity);
        return key;
    }
}
