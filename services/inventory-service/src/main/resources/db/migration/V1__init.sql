CREATE TABLE stock (
    store_id   text   NOT NULL,
    product_id text   NOT NULL,
    on_hand    int    NOT NULL,
    reserved   int    NOT NULL DEFAULT 0,
    version    bigint NOT NULL DEFAULT 1,
    PRIMARY KEY (store_id, product_id),
    -- Last line of defence against overselling.
    CONSTRAINT stock_never_oversold CHECK (reserved >= 0 AND reserved <= on_hand)
);

CREATE TABLE reservation (
    id         uuid        PRIMARY KEY,
    store_id   text        NOT NULL,
    product_id text        NOT NULL,
    user_id    text        NOT NULL,
    qty        int         NOT NULL CHECK (qty > 0),
    status     text        NOT NULL CHECK (status IN ('HELD', 'CONFIRMED', 'RELEASED', 'EXPIRED')),
    expires_at timestamptz NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (store_id, product_id) REFERENCES stock
);

CREATE INDEX reservation_due ON reservation (expires_at) WHERE status = 'HELD';
CREATE INDEX reservation_by_stock ON reservation (store_id, product_id);
