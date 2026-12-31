\echo Customer orders
EXPLAIN (ANALYZE, BUFFERS)
SELECT o.* FROM orders o WHERE customer_id = :actor ORDER BY created_at DESC, id DESC LIMIT 20;

\echo Executor jobs
EXPLAIN (ANALYZE, BUFFERS)
SELECT o.* FROM orders o WHERE executor_id = :actor ORDER BY created_at DESC, id DESC LIMIT 20;

\echo Available feed
EXPLAIN (ANALYZE, BUFFERS)
SELECT o.* FROM orders o WHERE status = 'PUBLISHED' AND accept_deadline > now()
AND customer_id <> :actor
AND NOT EXISTS (SELECT 1 FROM responses r WHERE r.order_id = o.id AND r.executor_id = :actor)
ORDER BY created_at DESC, id DESC LIMIT 20;

\echo Expiry batch
EXPLAIN (ANALYZE, BUFFERS)
SELECT id FROM orders WHERE status = 'PUBLISHED' AND accept_deadline <= now()
ORDER BY accept_deadline, id LIMIT 100;
