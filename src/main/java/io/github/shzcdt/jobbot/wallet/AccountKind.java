package io.github.shzcdt.jobbot.wallet;

/**
 * Вид аккаунта леджера (ADR-0004 п.2). Значения = строки в accounts.kind.
 * Системные аккаунты (CASH_BOOK, ESCROW) — синглтоны с owner_user_id NULL,
 * сидируются миграцией V4.
 */
public enum AccountKind {
    USER,
    CASH_BOOK,
    ESCROW
}
