CREATE INDEX idx_orders_customer_recent ON orders (customer_id, created_at DESC, id DESC);
CREATE INDEX idx_orders_executor_recent ON orders (executor_id, created_at DESC, id DESC);
CREATE INDEX idx_orders_published_recent ON orders (created_at DESC, id DESC) WHERE status = 'PUBLISHED';
CREATE INDEX idx_orders_expiry ON orders (accept_deadline, id) WHERE status = 'PUBLISHED';
CREATE INDEX idx_orders_auto_approve ON orders (auto_approve_at, id) WHERE status = 'DELIVERED';
DROP INDEX idx_orders_customer;
