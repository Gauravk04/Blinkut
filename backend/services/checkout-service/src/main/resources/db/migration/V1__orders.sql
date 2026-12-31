CREATE TABLE orders (
    id                uuid        PRIMARY KEY,
    reservation_id    uuid        NOT NULL UNIQUE, -- one order per reservation: no double confirm
    user_id           text        NOT NULL,
    store_id          text        NOT NULL,
    product_id        text        NOT NULL,
    qty               int         NOT NULL CHECK (qty > 0),
    amount            bigint      NOT NULL,
    status            text        NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMING', 'CONFIRMED',
                                  'CANCELLING', 'CANCELLED', 'REFUNDING', 'REFUNDED')),
    payment_requested boolean     NOT NULL DEFAULT false,
    payment_deadline  timestamptz NOT NULL,
    next_attempt_at   timestamptz NOT NULL DEFAULT now(),
    correlation_id    text        NOT NULL,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX orders_unfinished ON orders (next_attempt_at)
    WHERE status IN ('PENDING_PAYMENT', 'CONFIRMING', 'CANCELLING', 'REFUNDING');
