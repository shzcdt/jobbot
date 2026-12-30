ALTER TABLE orders ADD COLUMN request_id UUID;
ALTER TABLE orders ADD CONSTRAINT uq_orders_customer_request UNIQUE (customer_id, request_id);
