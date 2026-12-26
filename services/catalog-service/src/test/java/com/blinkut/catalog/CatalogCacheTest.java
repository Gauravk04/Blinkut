package com.blinkut.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class CatalogCacheTest {
    private final AtomicInteger level = new AtomicInteger(5);
    private final AtomicBoolean down = new AtomicBoolean();
    private final CatalogCache cache = new CatalogCache(store -> {
        if (down.get()) {
            throw new IllegalStateException("redis is down");
        }
        return List.of(new CatalogReadModel.ProductStock("milk", level.get()));
    }, new CatalogCacheProperties(Duration.ofMillis(50), Duration.ofMinutes(1), 10));

    @Test
    void keepsServingTheLastValueWhileTheReadModelIsDown() throws InterruptedException {
        assertThat(cache.products("s1").getFirst().available()).isEqualTo(5);
        down.set(true);
        Thread.sleep(100);

        cache.products("s1"); // starts a refresh that fails
        Thread.sleep(100);

        assertThat(cache.products("s1").getFirst().available()).isEqualTo(5);
    }

    @Test
    void showsAChangeAfterARefresh() throws InterruptedException {
        cache.products("s1");
        level.set(4);

        cache.refresh("s1");
        Thread.sleep(100);

        assertThat(cache.products("s1").getFirst().available()).isEqualTo(4);
    }
}
