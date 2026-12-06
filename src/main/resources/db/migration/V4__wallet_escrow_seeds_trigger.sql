-- V4 (по ADR-0004): системные аккаунты-сидры + инвариант суммы проводок + индексы.
-- Forward-only: V3 создала таблицы леджера БЕЗ сидов и триггера (см. комментарий V3).

-- Системные аккаунты-одиночки. ON CONFLICT DO NOTHING: повторный накат безопасен,
-- миграция идемпотентна. owner_user_id NULL — не привязаны к пользователям.
-- Ищутся сервисом по kind (ровно одна строка каждого системного kind).
INSERT INTO accounts (owner_user_id, kind)
VALUES (NULL, 'CASH_BOOK'), (NULL, 'ESCROW')
ON CONFLICT DO NOTHING;

-- Инвариант двойной записи: сумма проводок каждой entry = 0 (ADR-0004, Последствия).
-- CONSTRAINT TRIGGER DEFERRABLE INITIALLY DEFERRED: проверка на COMMIT транзакции —
-- пары проводок вставляются отдельными INSERT и не проходят обычный CHECK по строке.
-- Устойчиво к любому код-пути и raw SQL; сервис дополнительно валидирует fail-fast.
CREATE OR REPLACE FUNCTION check_entry_balance() RETURNS trigger AS $$
DECLARE
    entry_balance NUMERIC(19,4);
BEGIN
    SELECT COALESCE(SUM(amount), 0) INTO entry_balance
    FROM postings WHERE entry_id = NEW.entry_id;
    IF entry_balance <> 0 THEN
        RAISE EXCEPTION 'entry % не сходится в ноль: сумма проводок = %',
            NEW.entry_id, entry_balance;
    END IF;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

CREATE CONSTRAINT TRIGGER trg_entry_balance
    AFTER INSERT ON postings
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW
    EXECUTE FUNCTION check_entry_balance();

-- Индексы под запросы балансов и флипов (ADR-0004 решения 4/7):
-- баланс аккаунта: postings по account_id (V3 уже дала составной account_id+entry_id),
-- флип и сторно по entry_id:
CREATE INDEX idx_postings_entry ON postings (entry_id);
-- доступность = committed + pending: фильтр journal_entries по статусу:
CREATE INDEX idx_journal_entries_status ON journal_entries (status);
