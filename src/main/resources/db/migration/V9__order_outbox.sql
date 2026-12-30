CREATE TABLE order_outbox (
    sequence BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    event_id UUID NOT NULL UNIQUE,
    order_id BIGINT NOT NULL,
    payload JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    attempts INTEGER NOT NULL DEFAULT 0,
    published_at TIMESTAMPTZ
);

CREATE INDEX idx_order_outbox_due ON order_outbox (next_attempt_at, sequence)
    WHERE published_at IS NULL;
CREATE INDEX idx_order_outbox_pending_order ON order_outbox (order_id, sequence)
    WHERE published_at IS NULL;

CREATE TABLE notification_deliveries (
    event_id UUID NOT NULL,
    chat_id BIGINT NOT NULL,
    delivered_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (event_id, chat_id)
);
