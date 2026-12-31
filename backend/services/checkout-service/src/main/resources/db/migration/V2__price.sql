-- What a unit of a product costs, in paise. Products without a row cost the configured flat price.
CREATE TABLE price (
    product_id text   PRIMARY KEY,
    unit_price bigint NOT NULL CHECK (unit_price > 0)
);
