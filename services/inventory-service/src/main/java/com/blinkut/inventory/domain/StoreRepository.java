package com.blinkut.inventory.domain;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class StoreRepository {
    private static final double EARTH_RADIUS_KM = 6371;

    private final JdbcClient jdbc;
    private final NearbyProperties properties;

    StoreRepository(JdbcClient jdbc, NearbyProperties properties) {
        this.jdbc = jdbc;
        this.properties = properties;
    }

    public void locate(String storeId, GeoPoint at) {
        jdbc.sql("""
                        INSERT INTO store (store_id, latitude, longitude) VALUES (:store, :latitude, :longitude)
                        ON CONFLICT (store_id) DO UPDATE SET latitude = :latitude, longitude = :longitude""")
                .param("store", storeId)
                .param("latitude", at.latitude())
                .param("longitude", at.longitude())
                .update();
    }

    /**
     * Other stores that had enough of the product just now, nearest first. Only a shortlist: the
     * stock can be gone by the time it is reserved.
     */
    public List<String> nearestWithStock(StockKey soldOut, GeoPoint from, int qty) {
        return jdbc.sql("""
                        SELECT store_id FROM (
                            SELECT s.store_id, 2 * :radius * asin(sqrt(
                                       power(sin(radians(s.latitude - :latitude) / 2), 2)
                                       + cos(radians(:latitude)) * cos(radians(s.latitude))
                                       * power(sin(radians(s.longitude - :longitude) / 2), 2))) AS km
                              FROM stock k JOIN store s ON s.store_id = k.store_id
                             WHERE k.product_id = :product AND k.store_id <> :store
                               AND k.on_hand - k.reserved >= :qty) nearby
                         WHERE km <= :maxKm ORDER BY km, store_id LIMIT :limit""")
                .param("radius", EARTH_RADIUS_KM)
                .param("latitude", from.latitude())
                .param("longitude", from.longitude())
                .param("product", soldOut.productId())
                .param("store", soldOut.storeId())
                .param("qty", qty)
                .param("maxKm", properties.maxDistanceKm())
                .param("limit", properties.maxStores())
                .query(String.class)
                .list();
    }
}
