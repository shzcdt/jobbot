package io.github.shzcdt.jobbot.domain;

/**
 * Жизненный цикл заказа/сделки (architecture-map, раздел 4; образец — Avito/Upwork).
 *
 * PRE-DEAL:   DRAFT → PUBLISHED → ASSIGNED → IN_WORK → DELIVERED → COMPLETED
 * Отклонения: CANCELLED (заказчик/исполнитель), EXPIRED (таймаут accept / авто-approve),
 *             DISPUTED (спор до авто-approve).
 *
 * Статусы хранятся строкой (@Enumerated STRING), переходы — только через методы домена
 * в сервисном слое (фаза 3); валидные переходы задаются там же.
 */
public enum OrderStatus {
    DRAFT,
    PUBLISHED,
    ASSIGNED,
    IN_WORK,
    DELIVERED,
    COMPLETED,
    CANCELLED,
    EXPIRED,
    DISPUTED
}
