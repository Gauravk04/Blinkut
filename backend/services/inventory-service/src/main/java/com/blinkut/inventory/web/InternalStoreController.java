package com.blinkut.inventory.web;

import com.blinkut.common.web.ApiException;
import com.blinkut.common.web.ErrorCode;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import com.blinkut.inventory.domain.StoreRepository;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
class InternalStoreController {
    private static final int MAX_ID_LENGTH = 64;

    private final StoreRepository stores;

    InternalStoreController(StoreRepository stores) {
        this.stores = stores;
    }

    @RequiresPermission(Permission.STORE_MANAGE)
    @PutMapping("/internal/stores/{storeId}/location")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void locate(@PathVariable String storeId, @Valid @RequestBody LocationRequest location) {
        if (storeId.length() > MAX_ID_LENGTH) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        stores.locate(storeId, location.toPoint());
    }
}
