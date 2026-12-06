-- V3: кошелёк — ledger по принципу двойной записи (accounts, journal_entries, postings)
-- Дизайн согласован с ADR-0004; деньги: NUMERIC(19,4), BigDecimal в Java (ADR-0002 п.4)
-- Данные НЕ вставляются: сиды системных аккаунтов (CASH_BOOK) — забота сервисного слоя

-- Аккаунты. kind — значения приложения, enum AccountKind в Java:
-- 'USER' (кошелёк пользователя) | 'CASH_BOOK' (системная касса, owner_user_id NULL)
CREATE TABLE accounts (
    id            BIGSERIAL   PRIMARY KEY,
    owner_user_id BIGINT,               -- NULL для системных аккаунтов
    kind          VARCHAR(20) NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    -- каскад как для прочих ссылок на users (ADR-0002 п.6): аккаунт переживает удаление
    CONSTRAINT fk_accounts_owner_user FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE SET NULL
);

-- У пользователя ровно один USER-аккаунт (partial unique: CASH_BOOK не ограничен)
CREATE UNIQUE INDEX uq_accounts_owner_user ON accounts (owner_user_id) WHERE kind = 'USER';

-- Журнал операций: одна запись = одна операция (пополнение, hold, захват, возврат).
-- status — enum JournalEntryStatus в Java: 'PENDING' (hold) | 'COMMITTED' | 'VOIDED'.
-- idempotency_key — защита от дублей при ретраях клиента (паттерн Stripe).
-- ВАЖНО: инвариант «сумма проводок по entry = 0» на уровне SQL не проверяется
-- (без деферрибельного триггера нельзя); его держит сервисный слой + интеграционный
-- тест (ADR-0004). Переходы статусов (PENDING -> COMMITTED/VOIDED) — сервисный слой.
CREATE TABLE journal_entries (
    id              BIGSERIAL    PRIMARY KEY,
    order_id        BIGINT,               -- NULL для пополнений вне сделок
    idempotency_key VARCHAR(100) NOT NULL UNIQUE,
    status          VARCHAR(20)  NOT NULL,
    description     VARCHAR(255),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    -- ON DELETE SET NULL (не CASCADE): ledger иммутабелен, операция переживает удаление заказа
    CONSTRAINT fk_journal_entries_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE SET NULL
);

CREATE INDEX idx_journal_entries_order ON journal_entries (order_id);

-- Проводки: amount со знаком — дебет отрицательный, кредит положительный.
-- CHECK: нулевых проводок не бывает; сумма по entry = 0 — см. journal_entries.
-- Каскады НЕ ставятся: ledger иммутабелен, удалять проводки запрещено.
CREATE TABLE postings (
    id         BIGSERIAL     PRIMARY KEY,
    entry_id   BIGINT        NOT NULL,
    account_id BIGINT        NOT NULL,
    amount     NUMERIC(19,4) NOT NULL CHECK (amount <> 0),
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT fk_postings_entry   FOREIGN KEY (entry_id)   REFERENCES journal_entries (id),
    CONSTRAINT fk_postings_account FOREIGN KEY (account_id) REFERENCES accounts (id)
);

CREATE INDEX idx_postings_account_entry ON postings (account_id, entry_id);
