package com.blinkut.catalog;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CatalogController {
    private static final int MAX_ID_LENGTH = 64;

    record StoreProducts(String storeId, List<CatalogReadModel.ProductStock> products) {}

    record Replay(int partitions) {}

    private final CatalogCache cache;
    private final InventoryProjection projection;

    CatalogController(CatalogCache cache, InventoryProjection projection) {
        this.cache = cache;
        this.projection = projection;
    }

    @RequiresPermission(Permission.CATALOG_READ)
    @GetMapping("/api/stores/{storeId}/products")
    StoreProducts products(@PathVariable String storeId) {
        if (storeId.length() > MAX_ID_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        return new StoreProducts(storeId, cache.products(storeId));
    }

    @RequiresPermission(Permission.CATALOG_REPLAY)
    @PostMapping("/internal/catalog/replay")
    Replay replay() {
        return new Replay(projection.replay());
    }
}
