package com.blinkut.inventory.domain;

import com.blinkut.common.data.StateTable;

enum ReservationTable implements StateTable {
    RESERVATION;

    @Override
    public String tableName() {
        return "reservation";
    }
}
