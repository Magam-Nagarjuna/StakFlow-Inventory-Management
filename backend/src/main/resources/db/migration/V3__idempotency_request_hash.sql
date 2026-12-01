ALTER TABLE purchases
    ADD COLUMN request_hash VARCHAR(64);

ALTER TABLE sales
    ADD COLUMN request_hash VARCHAR(64);

ALTER TABLE stock_movements
    ADD COLUMN request_hash VARCHAR(64);
