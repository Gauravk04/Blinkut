CREATE TABLE product (
    id            text    PRIMARY KEY,
    name          text    NOT NULL,
    short_name    text,          -- the name on a popular card, where it differs
    description   text    NOT NULL DEFAULT '',
    price_paise   bigint  NOT NULL CHECK (price_paise > 0),
    unit          text    NOT NULL,
    image_url     text    NOT NULL,
    theme         text    NOT NULL CHECK (theme IN ('orange', 'pink', 'lime')),
    model         text    CHECK (model IN ('can', 'donut', 'bottle')),
    display_word  text,
    max_per_order int     NOT NULL DEFAULT 10 CHECK (max_per_order > 0),
    featured_rank int,
    popular_rank  int
);

INSERT INTO product (id, name, short_name, description, price_paise, unit, image_url, theme, model,
                     display_word, featured_rank, popular_rank)
VALUES
    ('sparkling-orange', 'Sparkling orange', NULL, 'Real orange juice with a light fizz. Comes to you ice cold.',
     6000, '300 ml', '/images/can.webp', 'orange', 'can', 'Orange', 1, NULL),
    ('strawberry-donut', 'Strawberry donut', NULL, 'Soft dough, strawberry glaze and plenty of sprinkles.',
     11000, '1 piece', '/images/donut.webp', 'pink', 'donut', 'Donut', 2, NULL),
    ('cold-pressed-lime', 'Cold pressed lime', 'Lime juice', 'Whole limes, pressed this morning. Sharp, green and fresh.',
     9000, '250 ml', '/images/bottle.webp', 'lime', 'bottle', 'Lime', 3, 4),
    ('strawberries', 'Strawberries', NULL, '', 12000, '200 g', '/images/strawberries.webp', 'pink', NULL, NULL, NULL, 1),
    ('avocado', 'Avocado', NULL, '', 9500, '1 piece', '/images/avocado.webp', 'lime', NULL, NULL, NULL, 2),
    ('oranges', 'Oranges', NULL, '', 8000, '4 pieces', '/images/oranges.webp', 'orange', NULL, NULL, NULL, 3);

CREATE TABLE basket (
    id         uuid        PRIMARY KEY,
    user_id    text        NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE basket_line (
    basket_id  uuid        NOT NULL REFERENCES basket ON DELETE CASCADE,
    product_id text        NOT NULL REFERENCES product,
    quantity   int         NOT NULL CHECK (quantity > 0),
    added_at   timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (basket_id, product_id)
);

-- An order for a whole basket. Each line is bought through its own reservation and checkout order.
CREATE TABLE web_order (
    id          uuid        PRIMARY KEY,
    user_id     text        NOT NULL,
    idem_key    text        NOT NULL,
    basket_id   uuid        NOT NULL,
    address_id  text        NOT NULL,
    submitted   boolean     NOT NULL DEFAULT false,
    lease_until timestamptz NOT NULL, -- while in the future, one request is placing it
    created_at  timestamptz NOT NULL DEFAULT now(),
    UNIQUE (user_id, idem_key)
);

CREATE TABLE web_order_line (
    order_id         uuid    NOT NULL REFERENCES web_order ON DELETE CASCADE,
    product_id       text    NOT NULL REFERENCES product,
    name             text    NOT NULL,
    quantity         int     NOT NULL CHECK (quantity > 0),
    unit_price       bigint  NOT NULL CHECK (unit_price > 0),
    reservation_id   uuid,
    checkout_order_id uuid,
    failed           boolean NOT NULL DEFAULT false,
    PRIMARY KEY (order_id, product_id)
);
