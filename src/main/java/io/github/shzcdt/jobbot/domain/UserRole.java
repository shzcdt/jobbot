package io.github.shzcdt.jobbot.domain;

/**
 * Роли пользователя. В v1 у пользователя одна текущая роль (переключаемая),
 * m2m-таблица ролей прототипа упрощена — см. ADR-0002.
 */
public enum UserRole {
    CUSTOMER,   // публикует задания
    EXECUTOR,   // откликается и выполняет
    ADMIN       // модерация
}
