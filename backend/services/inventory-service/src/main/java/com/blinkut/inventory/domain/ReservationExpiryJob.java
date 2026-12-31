package com.blinkut.inventory.domain;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Safe to run on several instances: the guarded status change lets only one expire a reservation. */
@Component
class ReservationExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(ReservationExpiryJob.class);

    private final ReservationService service;

    ReservationExpiryJob(ReservationService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${blinkut.reservation.expiry-interval:1s}")
    void expireOverdue() {
        for (UUID id : service.findExpired()) {
            try {
                service.expire(id);
            } catch (RuntimeException e) {
                log.warn("Could not expire reservation {}, will retry", id, e);
            }
        }
    }
}
