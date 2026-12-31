package com.blinkut.catalog;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** For the store operator: what is selling fast enough to need restocking. */
@RestController
class RestockController {
    private static final int MAX_ID_LENGTH = 64;
    private static final double MILLIS_PER_MINUTE = 60_000;

    record Suggestion(String productId, int available, long soldInWindow, double soldPerMinute,
            double minutesUntilStockOut, long suggestedQuantity) {}

    record Suggestions(String storeId, long windowMinutes, long coverMinutes, List<Suggestion> products) {}

    private final CatalogReadModel readModel;
    private final SalesLog sales;
    private final RestockProperties properties;

    RestockController(CatalogReadModel readModel, SalesLog sales, RestockProperties properties) {
        this.readModel = readModel;
        this.sales = sales;
        this.properties = properties;
    }

    @RequiresPermission(Permission.RESTOCK_READ)
    @GetMapping("/internal/stores/{storeId}/restock-suggestions")
    Suggestions suggestions(@PathVariable String storeId) {
        if (storeId.length() > MAX_ID_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        var products = readModel.products(storeId).stream()
                .flatMap(product -> suggest(storeId, product).stream())
                .sorted(Comparator.comparingDouble(Suggestion::minutesUntilStockOut))
                .toList();
        return new Suggestions(storeId, properties.window().toMinutes(), properties.cover().toMinutes(), products);
    }

    /** Empty unless the product is selling and the stock will not last for the cover period. */
    private Optional<Suggestion> suggest(String storeId, CatalogReadModel.ProductStock product) {
        long sold = sales.sold(storeId, product.productId());
        double perMinute = sold / (properties.window().toMillis() / MILLIS_PER_MINUTE);
        double coverMinutes = properties.cover().toMillis() / MILLIS_PER_MINUTE;
        long wanted = (long) Math.ceil(perMinute * coverMinutes) - product.available();
        if (wanted <= 0) {
            return Optional.empty();
        }
        return Optional.of(new Suggestion(product.productId(), product.available(), sold, perMinute,
                product.available() / perMinute, wanted));
    }
}
