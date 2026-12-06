# JobBot 2.0 — Telegram-маркетплейс студзаданий

[![CI](https://github.com/shzcdt/jobbot/actions/workflows/ci.yml/badge.svg)](https://github.com/shzcdt/jobbot/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

Студенты публикуют задания (лабы, подготовка к КТ) с ценой и дедлайном, исполнители откликаются,
сделка проходит через безопасное «бронирование» баланса (эскроу-леджер), по завершении —
отзывы и рейтинг исполнителя.

> Учебный проект: реальные платежные шлюзы не подключены. Эскроу моделируется леджером приложения
> (accounts / journal_entries / postings), пополнение — через системный CASH_BOOK-аккаунт.
> Ключевые архитектурные решения — в [docs/adr/](docs/adr/).

## Архитектура

```mermaid
flowchart LR
    TG[Telegram] <-->|long polling| F[TelegramFacade + FSM handlers]
    F --> S[Сервисы домена: orders / deals / wallet / reviews]
    S --> R[(PostgreSQL + Flyway)]
    S --> E[События: @TransactionalEventListener + Modulith]
    E --> N[Нотификации и пересчёт рейтинга]
```

Подробная карта архитектуры и принятых паттернов — см. `docs/adr/` и прототип концепции.

## Быстрый старт

```bash
cp .env.example .env          # подставь свой BOT_TOKEN от @BotFather
./mvnw -DskipTests package    # собрать jar для образа бота
docker compose up -d --build  # PostgreSQL + бот (Flyway накатит схему сам)
```

Готово: напиши боту `/start` в Telegram. Логи: `docker compose logs -f bot`.

> Демо-гиф и скриншоты диалога — TODO.

## Тестирование

```bash
./mvnw test     # unit-тесты (Docker не нужен)
./mvnw verify   # + интеграционные *IT на Testcontainers (нужен Docker)
```

Smoke-набор на каждый PR: контекст Spring поднимается; Flyway накатывает схему на чистый
PostgreSQL (Testcontainers, в CI); фасад обрабатывает фейковый Update end-to-end.

**Покрытие**: `./mvnw verify` создаёт отчёт `target/site/jacoco/index.html`;
на wallet-пакет действует порог ≥70% строк ( ломает сборку при недоборе).

## Развёртывание на своём сервере

1. Склонируй репо, положи `.env` с реальным `BOT_TOKEN`
2. `./mvnw -DskipTests package && docker compose up -d --build`
3. Схему БД Flyway накатит при старте бота; миграции forward-only — обновления
   без ручных шагов (`git pull && ./mvnw -DskipTests package && docker compose up -d --build`)

## Архитектура (кратко)

- **Telegram-слой** (`bot/`): фасад + FSM на enum + callback-реестр `prefix:payload`;
  типы `org.telegram.*` не покидают пакет
- **Домен** (`service/`, `domain/`): статусы сделки по карте `OrderTransitions`,
  атомарный захват, эскроу-леджер (`wallet/`: hold → commit/void, идемпотентность),
  отзывы, доменные события + уведомления AFTER_COMMIT
- **Таймауты** (`OrderTimeoutJob`): EXPIRED / авто-принятие, ShedLock на кластер
- **Деньги не в колонах**: баланс = SUM по проводкам; все решения — в [docs/adr/](docs/adr/)

## Стек

Java 21 (Temurin) · Spring Boot 3.5.x · PostgreSQL 16 · Flyway ·
telegrambots 10.4.x (long polling) · Spring Modulith 1.4.x (события) ·
ShedLock 7.x · bucket4j 8.x · Testcontainers · Docker Compose · GitHub Actions

## Лицензия

[MIT](LICENSE)
