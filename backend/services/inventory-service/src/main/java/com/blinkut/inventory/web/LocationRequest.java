package com.blinkut.inventory.web;

import com.blinkut.inventory.domain.GeoPoint;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

/** A location as sent by a client, in degrees. */
record LocationRequest(
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude) {

    GeoPoint toPoint() {
        return new GeoPoint(latitude, longitude);
    }
}
