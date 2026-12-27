-- Where each store is, for offering the nearest one when the chosen store is sold out.
CREATE TABLE store (
    store_id  text             PRIMARY KEY,
    latitude  double precision NOT NULL CHECK (latitude BETWEEN -90 AND 90),
    longitude double precision NOT NULL CHECK (longitude BETWEEN -180 AND 180)
);

CREATE INDEX stock_by_product ON stock (product_id);
