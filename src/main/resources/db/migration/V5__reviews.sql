-- V5: двусторонние отзывы на завершённые сделки (ADR-0005 п.7–8, architecture-map раздел 8)
CREATE TABLE reviews (
    id         BIGSERIAL   PRIMARY KEY,
    order_id   BIGINT      NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    author_id  BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    target_id  BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    rating     SMALLINT    NOT NULL CHECK (rating BETWEEN 1 AND 5),
    body       TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- один отзыв на заказ от одной стороны (как у Fiverr)
    CONSTRAINT uq_review_order_author UNIQUE (order_id, author_id),
    -- автор оценивает оппонента сделки, а не третье лицо
    CONSTRAINT ck_review_participant CHECK (author_id <> target_id)
);

CREATE INDEX idx_reviews_target ON reviews (target_id, rating);
