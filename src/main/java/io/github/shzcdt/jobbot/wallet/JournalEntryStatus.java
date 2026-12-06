package io.github.shzcdt.jobbot.wallet;

/**
 * Статус операции леджера (ADR-0004 п.3).
 * PENDING (hold) → COMMITTED (approve) | VOIDED (cancel/EXPIRED).
 * COMMITTED и VOIDED терминальны; flip — guarded-запросом WHERE status='PENDING'.
 */
public enum JournalEntryStatus {
    PENDING,
    COMMITTED,
    VOIDED
}
