ALTER TABLE purchases
    ADD COLUMN idempotency_key VARCHAR(128) UNIQUE;

ALTER TABLE sales
    ADD COLUMN idempotency_key VARCHAR(128) UNIQUE;

ALTER TABLE stock_movements
    ADD COLUMN reason VARCHAR(500),
    ADD COLUMN idempotency_key VARCHAR(128) UNIQUE;

CREATE UNIQUE INDEX uq_categories_name_lower ON categories (LOWER(name));
CREATE UNIQUE INDEX uq_products_sku_lower ON products (LOWER(sku));

CREATE INDEX idx_purchases_purchase_date ON purchases(purchase_date);
CREATE INDEX idx_sales_sale_date ON sales(sale_date);
CREATE INDEX idx_stock_movements_type_created ON stock_movements(movement_type, created_at);
CREATE INDEX idx_audit_logs_entity ON audit_logs(entity_type, entity_id, created_at);
