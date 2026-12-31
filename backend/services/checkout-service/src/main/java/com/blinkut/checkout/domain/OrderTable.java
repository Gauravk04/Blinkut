package com.blinkut.checkout.domain;

import com.blinkut.common.data.StateTable;

enum OrderTable implements StateTable {
    ORDERS;

    @Override
    public String tableName() {
        return "orders";
    }
}
