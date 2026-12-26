package com.blinkut.catalog;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.LoadingCache;
import java.util.List;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * A short in-process cache over the read model. Refreshing happens in the background while the old
 * value is still served, so a slow or failing Redis does not slow down or empty the catalog.
 */
@Component
public class CatalogCache {
    private final LoadingCache<String, List<CatalogReadModel.ProductStock>> cache;

    @Autowired
    CatalogCache(CatalogReadModel readModel, CatalogCacheProperties properties) {
        this(readModel::products, properties);
    }

    CatalogCache(Function<String, List<CatalogReadModel.ProductStock>> loader,
            CatalogCacheProperties properties) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(properties.maxStores())
                .refreshAfterWrite(properties.ttl())
                .expireAfterWrite(properties.staleLimit())
                .build(loader::apply);
    }

    public List<CatalogReadModel.ProductStock> products(String storeId) {
        return cache.get(storeId);
    }

    /** Reloads a cached store after its stock changed. Concurrent calls share one reload. */
    public void refresh(String storeId) {
        if (cache.asMap().containsKey(storeId)) {
            cache.refresh(storeId);
        }
    }
}
