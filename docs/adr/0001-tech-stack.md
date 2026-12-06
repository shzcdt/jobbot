# ADR-0001: Технологический стек и ключевые ограничения

- Дата: 2026-12-04
- Статус: **Accepted** — не пересматривать без владельца проекта

## Контекст

JobBot 2.0 — учебный проект-маркетплейс студзаданий (Telegram-бот на Java). Цели:
production-grade практика (статусы сделки, эскроу-леджер, идемпотентность) и витрина
для откликов на стажировки. Версии валидированы по Maven Central 04.12.2026; API
telegrambots сверен по исходникам rubenlagus/TelegramBots (линия 10.4.0).

## Решения

1. **Java 21 (Temurin), Maven, Spring Boot 3.5.16** — последняя стабильная версия линейки 3.x
   (следующая мажорная — 4.x, вне рамок проекта).
2. **PostgreSQL 16 + Flyway**: схема БД только через миграции; Hibernate `ddl-auto: validate`.
3. **Telegram**: `org.telegram:telegrambots` **10.4.0** через `telegrambots-bom` +
   `telegrambots-springboot-longpolling-starter`. Bot-бин реализует `SpringLongPollingBot`
   (`getBotToken()` + `getUpdatesConsumer()`); фасад `TelegramFacade implements
   LongPollingUpdateConsumer`. Транспорт — long polling (webhook в v1 не делаем, фасад
   изолирует транспорт; направление описано в docs/future-work.md).
   Альтернатива `pengrad/java-telegram-bot-api` отклонена: rubenlagus — де-факто стандарт
   туториалов, ниже порог входа; вернуться к сравнению можно отдельным ADR.
4. **Изоляция Telegram-типов**: `org.telegram.*` не покидают пакет `bot/`; сервисы и домен
   работают с собственными DTO (правило из architecture-map, раздел 2).
5. **События v1**: Spring `@TransactionalEventListener` (AFTER_COMMIT) + Spring Modulith
   (BOM **1.4.14** — линия для Boot 3.5; линии Modulith 2.x таргетят Spring Boot 4 и
   несовместимы с 3.5 — проверено фактически при реализации фазы 5: NoClassDefFoundError
   Boot-4-классов на 2.0.10). Kafka в v1 не подключается; эволюция (transactional outbox +
   Kafka) описана в docs/future-work.md.
6. **Деньги**: `BigDecimal` в Java, `NUMERIC(19,4)` в PostgreSQL; леджер
   accounts / journal_entries / postings; проводки immutable (исправление = сторно).
7. **Корневой пакет**: `io.github.shzcdt.jobbot`.
8. **Секреты** только через env (`BOT_TOKEN`, `DATABASE_*`); `.env` в `.gitignore`
   с первого коммита; в репозитории только `.env.example`.

## Последствия

- Локальная машина без Docker допустима: unit-тесты (`mvn test`) идут везде,
  интеграционные (`*IT`, Testcontainers) — в CI (`mvn verify`).
- Spring Statemachine не используется (проект перенесён в spring-attic) — FSM диалогов
  на enum + хендлер-на-состояние (architecture-map, раздел 3).
- Modulith 2.0.10 валидируется фактическим запуском в фазе 5; при несовместимости —
  отдельный ADR с заменой (не молча).
