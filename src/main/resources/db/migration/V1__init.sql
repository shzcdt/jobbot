-- V1: базовая доменная схема (прототип: github.com/shzcdt/JobBot-, таблица responses — референс)
-- Деньги: NUMERIC(19,4), BigDecimal в Java (ADR-0001 п.6)

CREATE TABLE users (
    id           BIGSERIAL PRIMARY KEY,
    telegram_id  BIGINT       NOT NULL UNIQUE,
    username     VARCHAR(100),
    active_role  VARCHAR(20),          -- enum UserRole в Java; NULL = не выбрана
                                         -- (current_role — reserved word в PostgreSQL)
    is_blocked   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE executor_profiles (
    id          BIGSERIAL PRIMARY KEY,
    executor_id BIGINT       NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    name        VARCHAR(255) NOT NULL,
    description TEXT         NOT NULL
);

CREATE TABLE orders (
    id               BIGSERIAL PRIMARY KEY,
    title            VARCHAR(255)  NOT NULL,
    description      TEXT          NOT NULL,
    price            NUMERIC(19,4) NOT NULL CHECK (price >= 0),
    status           VARCHAR(20)   NOT NULL DEFAULT 'DRAFT',   -- enum OrderStatus
    customer_id      BIGINT        REFERENCES users (id) ON DELETE SET NULL,
    executor_id      BIGINT        REFERENCES users (id) ON DELETE SET NULL,
    accept_deadline  TIMESTAMPTZ,  -- заполняется при PUBLISHED (24ч, фаза 6)
    auto_approve_at  TIMESTAMPTZ,  -- заполняется при DELIVERED (14 дней, фаза 6)
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE INDEX idx_orders_status   ON orders (status);
CREATE INDEX idx_orders_customer ON orders (customer_id);

CREATE TABLE responses (
    id          BIGSERIAL PRIMARY KEY,
    order_id    BIGINT      NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    executor_id BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- защита от двойного отклика одного исполнителя на заказ (уровень БД, как в прототипе)
    CONSTRAINT uq_response_executor_order UNIQUE (order_id, executor_id)
);

CREATE INDEX idx_responses_executor ON responses (executor_id);
