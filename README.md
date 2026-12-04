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
cp .env.example .env    # подставь свой BOT_TOKEN от @BotFather
docker compose up -d    # PostgreSQL (добавляется в фазе 7)
./mvnw spring-boot:run
```

> TODO(фаза 7): docker-compose.yml в репо, one-command start, демо-гиф и скриншоты.

## Тестирование

```bash
./mvnw test     # unit-тесты (Docker не нужен)
./mvnw verify   # + интеграционные *IT на Testcontainers (нужен Docker)
```

Smoke-набор на каждый PR: контекст Spring поднимается; Flyway накатывает схему на чистый
PostgreSQL (Testcontainers, в CI); фасад обрабатывает фейковый Update end-to-end.

## Стек

Java 21 (Temurin) · Spring Boot 3.5.x · PostgreSQL 16 · Flyway ·
telegrambots 10.4.x (long polling) · Spring Modulith (события) · Testcontainers · GitHub Actions

## Лицензия

[MIT](LICENSE)
