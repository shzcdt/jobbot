# ADR-0002: Доменная модель Фазы 1 (users, orders, responses, executor_profiles)

- Дата: 2026-12-04
- Статус: Accepted

## Контекст

Python-прототип (github.com/shzcdt/JobBot-) задал домен: User/Role/UserRole (m2m), Order,
Response, ExecutorProfile. Порт на Java/Spring Boot — шанс исправить упрощения прототипа
(в нём не было статусов заказа, дедлайнов, сделки) и не тащить лишнего.

## Решения

1. **Роли**: enum `UserRole {CUSTOMER, EXECUTOR, ADMIN}` одной колонкой `users.active_role`
   (имя `current_role` недопустимо — reserved word PostgreSQL).
   M2M-таблицы `roles`/`user_roles` из прототипа НЕТ: в v1 у пользователя одна переключаемая
   роль, и она — часть состояния пользователя. Если появится «один аккаунт — несколько ролей»,
   вернём m2m отдельным ADR.
2. **Статусы заказа**: enum `OrderStatus` с полным набором сразу
   (DRAFT, PUBLISHED, ASSIGNED, IN_WORK, DELIVERED, COMPLETED, CANCELLED, EXPIRED, DISPUTED) —
   колонка `VARCHAR(20)`, `@Enumerated(STRING)` (виден в БД, безопасен к переупорядочиванию).
   Валидные переходы и их enforcement — сервисный слой (фаза 3).
3. **Дедлайны**: колонки `orders.accept_deadline` (24ч на accept) и `orders.auto_approve_at`
   (14 дней после DELIVERED, как у Upwork) создаются сразу, заполняются в фазе 3/6 —
   чтобы таймаут-джоба (фаза 6) не требовала миграций.
4. **Деньги**: `NUMERIC(19,4)` + `CHECK (price >= 0)`, в Java строго `BigDecimal`.
5. **Отклики**: уникальность `(order_id, executor_id)` на уровне БД (частично уже была в
   прототипе) + индекс по исполнителю. Класс `OrderResponseEntity` — чтобы не конфликтовать
   по имени со `spring.http.ResponseEntity`.
6. **Каскады**: заказ → отклики `ON DELETE CASCADE`; ссылки на users — `ON DELETE SET NULL`
   (заказ переживает удаление участника, аудит статусов остаётся целым).

## Последствия

- Таблицы `deals`, `wallet`/ledger, `reviews`, `idempotency_keys` — отдельные миграции
  V2+ в фазах 4–5 (каждая фаза несёт свою схему и откат вперёд-only: migrations не редактируются).
- Запрос «лента доступных заказов для исполнителя» (исключить свои + уже откликнутые) —
  фаза 3 (сервис + @Query), не фаза 1.
