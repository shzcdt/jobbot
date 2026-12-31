\set ON_ERROR_STOP on
\pset pager off
BEGIN;
SHOW transaction_isolation;

INSERT INTO users (telegram_id)
SELECT -9000000 - n FROM generate_series(1, 2000) n;

INSERT INTO orders (title, description, price, status, customer_id, executor_id, accept_deadline,
                    auto_approve_at, created_at)
SELECT 'Synthetic order', 'EXPLAIN fixture', 10,
       CASE WHEN n % 10 = 0 THEN 'PUBLISHED' WHEN n % 10 = 1 THEN 'DELIVERED' ELSE 'COMPLETED' END,
       customer.id, executor.id, now() + (n % 97 - 20) * interval '1 minute',
       now() + (n % 56 - 10) * interval '1 minute', now() - n * interval '1 second'
FROM generate_series(1, 100000) n
JOIN users customer ON customer.telegram_id = -9000001 - n % 1999
JOIN users executor ON executor.telegram_id = -9000002 - n % 1999;

ANALYZE users;
ANALYZE orders;
SELECT id AS actor FROM users WHERE telegram_id = -9000151 \gset

\echo Before V8 indexes
SAVEPOINT before_v8;
DROP INDEX idx_orders_customer_recent, idx_orders_executor_recent, idx_orders_published_recent,
           idx_orders_expiry, idx_orders_auto_approve;
CREATE INDEX idx_orders_customer ON orders (customer_id);
\ir explain_queries.sql
ROLLBACK TO SAVEPOINT before_v8;

\echo With V8 indexes
\ir explain_queries.sql
ROLLBACK;
