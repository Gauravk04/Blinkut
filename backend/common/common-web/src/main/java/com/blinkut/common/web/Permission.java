package com.blinkut.common.web;

import java.util.Set;

/**
 * Every permission in the system and the roles that hold it. An endpoint names one of these with
 * {@link RequiresPermission}; to change who may call it, change it here.
 */
public enum Permission {
    CATALOG_READ(Role.USER),
    CART_RESERVE(Role.USER),
    CHECKOUT_CREATE(Role.USER),
    ORDER_READ(Role.USER),

    RESERVATION_MANAGE(Role.SERVICE),
    STORE_MANAGE(Role.SERVICE),
    PRICE_MANAGE(Role.SERVICE),
    RESTOCK_READ(Role.SERVICE),
    PAYMENT_MANAGE(Role.SERVICE),
    CATALOG_REPLAY(Role.SERVICE),
    DEAD_LETTER_MANAGE(Role.SERVICE),
    OPS_ASK(Role.SERVICE);

    private final Set<Role> roles;

    Permission(Role... roles) {
        this.roles = Set.of(roles);
    }

    /** Whether a caller with this role holds the permission. */
    public boolean isGrantedTo(Role role) {
        return roles.contains(role);
    }
}
