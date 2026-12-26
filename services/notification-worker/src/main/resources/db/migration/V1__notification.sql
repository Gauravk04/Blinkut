CREATE TABLE notification (
    id         bigserial   PRIMARY KEY,
    order_id   uuid        NOT NULL,
    user_id    text        NOT NULL,
    type       text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX notification_by_order ON notification (order_id);
