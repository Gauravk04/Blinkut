package com.blinkut.checkout.web;

import com.blinkut.checkout.domain.PriceRepository;
import com.blinkut.common.web.Permission;
import com.blinkut.common.web.RequiresPermission;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Lets a selling service say what its products cost. */
@RestController
class InternalPriceController {
    record PriceRequest(@Min(1) long unitPrice) {}

    private final PriceRepository prices;

    InternalPriceController(PriceRepository prices) {
        this.prices = prices;
    }

    @RequiresPermission(Permission.PRICE_MANAGE)
    @PutMapping("/internal/prices/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void set(@PathVariable @Size(max = 64) String productId, @Valid @RequestBody PriceRequest price) {
        prices.set(productId, price.unitPrice());
    }
}
