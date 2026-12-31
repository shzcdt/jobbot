# JobBot 2.0

Telegram-маркетплейс учебных заданий на Java 21. Заказчик публикует задание, исполнитель берёт и сдаёт его, а заказчик принимает результат. Виртуальный кошелёк резервирует сумму при публикации, переводит её исполнителю при принятии или возвращает при отмене и истечении срока. После завершения обе стороны могут оставить отзыв.

## Архитектура

```mermaid
flowchart LR
    TG[Telegram long polling] --> BOT[Telegram adapter]
    HTTP[REST client] --> API[REST adapter / Spring Security]
    BOT --> FSM[(Redis dialog snapshot)]
    BOT --> APP[Order and review use cases]
    API --> APP
    BOT --> WAL[Wallet ledger]
    API --> WAL
    APP --> WAL
    APP --> REPO[JPA repositories]
    REPO --> PG[(PostgreSQL)]
    WAL --> PG
    APP -->|domain events in transaction| OB[Outbox writer]
    OB --> PG
    PG --> RELAY[Outbox relay]
    RELAY --> K[Kafka]
    K --> N[Notification worker]
    N -->|delivery receipts| PG
    N -->|Telegram adapter| TG
    N -->|after retries| DLT[Kafka DLT]
    PROM[Prometheus] -.->|scrapes| API
    PROM -.->|scrapes| N
    G[Grafana] --> PROM
```

Заказы, аудит переходов и проводки обновляются в одной транзакции. Spring Modulith проверяет объявленные зависимости пакетов, включая явный интерфейс событий. Worker запускается отдельным процессом с профилем `notifications`. Веб-порт в этом процессе обслуживает Actuator. PostgreSQL хранит журнал сделок и уведомлений. Redis хранит временный снимок Telegram-диалога.

```mermaid
erDiagram
    USERS {
        bigint id PK
        bigint telegram_id UK
        varchar active_role
        boolean is_blocked
    }
    ORDERS {
        bigint id PK
        bigint customer_id FK
        bigint executor_id FK
        uuid request_id
        numeric price
        varchar status
        timestamptz accept_deadline
        timestamptz auto_approve_at
    }
    ACCOUNTS {
        bigint id PK
        bigint owner_user_id FK
        varchar kind
    }
    JOURNAL_ENTRIES {
        bigint id PK
        bigint order_id FK
        varchar idempotency_key UK
        varchar status
    }
    POSTINGS {
        bigint id PK
        bigint entry_id FK
        bigint account_id FK
        numeric amount
    }
    ORDER_OUTBOX {
        bigint sequence PK
        uuid event_id UK
        bigint order_id
        jsonb payload
        timestamptz published_at
    }
    NOTIFICATION_DELIVERIES {
        uuid event_id PK
        bigint chat_id PK
        timestamptz delivered_at
    }
    USERS o|--o{ ORDERS : customer
    USERS o|--o{ ORDERS : executor
    USERS ||--o| EXECUTOR_PROFILES : profile
    USERS ||--o{ RESPONSES : executor
    ORDERS ||--o{ RESPONSES : responses
    ORDERS ||--o{ ORDER_STATUS_HISTORY : history
    USERS o|--o{ ORDER_STATUS_HISTORY : actor
    ORDERS ||--o{ REVIEWS : reviews
    USERS ||--o{ REVIEWS : author
    USERS ||--o{ REVIEWS : target
    USERS o|--o| ACCOUNTS : owner
    ORDERS o|--o{ JOURNAL_ENTRIES : escrow
    JOURNAL_ENTRIES ||--o{ POSTINGS : entry
    ACCOUNTS ||--o{ POSTINGS : account
    ORDERS ||..o{ ORDER_OUTBOX : aggregate_id
    ORDER_OUTBOX ||..o{ NOTIFICATION_DELIVERIES : event_id
```

Пунктирные связи основаны на идентификаторах событий и агрегатов. `shedlock` хранит аренду планировщика. Схема версионируется миграциями Flyway. [Миграции](src/main/resources/db/migration)

## Технологии и причины выбора

| Технология | Задача в проекте |
|---|---|
| Java 21, Spring Boot, Spring Modulith | Один доменный код для двух входов, управляемые транзакции и проверка границ модулей |
| PostgreSQL, JPA, Flyway | Блокировки строк, ограничения, транзакции и воспроизводимая схема |
| Kafka | Доставка уведомлений независимо от HTTP и Telegram polling, сохранение ключа заказа при публикации |
| Redis, Caffeine, Bucket4j | TTL и атомарные шаги диалога в Redis, ограниченные по размеру локальные кеши, локальный лимит для одного poller |
| Spring Security, Bean Validation, springdoc | Доступ по bearer-учётным данным, валидация на границе API и OpenAPI |
| Testcontainers, JUnit 5, Mockito, JaCoCo | Тесты с реальными PostgreSQL, Kafka и Redis, изоляция бизнес-сценариев и проверка покрытия |
| Docker Compose, GitHub Actions, Micrometer, Prometheus, Grafana | Локальный стенд, CI со сборкой и отчётами, проверка метрик REST, outbox и worker |

## Локальный запуск

Нужны JDK 21, Docker с Compose и Python 3 для нагрузочного сценария. Maven Wrapper входит в репозиторий.

```bash
./mvnw -B -ntp clean verify
cp .env.example .env
export JOBBOT_API_CUSTOMER_TOKEN=jobbot-local-fixture-customer-00000000
export JOBBOT_API_EXECUTOR_TOKEN=jobbot-local-fixture-executor-00000000
export JOBBOT_API_OPERATOR_TOKEN=jobbot-local-fixture-operator-00000000
docker compose --profile observability up -d --build --wait
```

Эти строки задают демонстрационные учётные данные. Compose по умолчанию запускает Telegram-адаптер с пустым `BOT_TOKEN` и выключенным polling. API, Prometheus и Grafana доступны локально на портах 8080, 9090 и 3000. Стандартная локальная учётная запись Grafana — `admin/admin`, дашборд называется **JobBot**. Остановить стенд можно через `docker compose --profile observability down`.

На macOS с Colima для Testcontainers укажите `DOCKER_HOST=unix://$HOME/.colima/default/docker.sock` и `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`. При запуске JAR без Compose Kafka и Redis включаются через `JOBBOT_KAFKA_ENABLED` и `JOBBOT_REDIS_ENABLED`. В минимальном режиме уведомления обрабатывает локальный слушатель после фиксации транзакции, а диалоги живут в ограниченном локальном кеше.

## HTTP API

Swagger UI доступен по `http://localhost:8080/swagger-ui.html`, спецификация по `http://localhost:8080/v3/api-docs`. Запросы к `/api/v1` используют заголовок `Authorization: Bearer …`. Идентификатор пользователя берётся из настроенной учётной записи, привязанной к синтетическому Telegram ID.

| Метод и путь | Доступ и семантика |
|---|---|
| `GET /api/v1/orders?scope=AVAILABLE&page=0&size=20` | `MEMBER`. Также доступны `OWNED` и `JOBS`, ответ содержит `hasNext` |
| `GET /api/v1/orders/{id}` | `MEMBER`. Текущая публикация или сделка с участием пользователя |
| `POST /api/v1/orders` | `MEMBER`. Поля `title`, `description`, `price`. Заголовок `Idempotency-Key` в формате UUID |
| `POST /api/v1/orders/{id}/actions/{action}` | `MEMBER`. Действия `PUBLISH`, `CAPTURE`, `START`, `DELIVER`, `APPROVE`, `CANCEL`. Для отмены можно передать `{"reason":"…"}` |
| `POST /api/v1/orders/{id}/reviews` | Участник завершённой сделки. Поля `rating` от 1 до 5 и опциональное `body` |
| `GET /api/v1/wallet` | `MEMBER`. Доступный виртуальный баланс |
| `POST /api/v1/ops/wallets/{telegramId}/top-ups` | `OPERATOR`. Пополнение зарегистрированного пользователя. Поля `amount`, `description`, заголовок `Idempotency-Key` |

```bash
curl -fsS -H "Authorization: Bearer $JOBBOT_API_CUSTOMER_TOKEN" \
  http://localhost:8080/api/v1/wallet

curl -fsS -X POST http://localhost:8080/api/v1/ops/wallets/10001/top-ups \
  -H "Authorization: Bearer $JOBBOT_API_OPERATOR_TOKEN" \
  -H "Idempotency-Key: 5ccc1b14-68d9-4165-b92c-bc1ed52ffd35" \
  -H 'Content-Type: application/json' -d '{"amount":100,"description":"Virtual demo"}'

curl -fsS -X POST http://localhost:8080/api/v1/orders \
  -H "Authorization: Bearer $JOBBOT_API_CUSTOMER_TOKEN" \
  -H "Idempotency-Key: 00821113-5df3-4523-8205-9816972c2503" \
  -H 'Content-Type: application/json' \
  -d '{"title":"Лабораторный отчёт","description":"Подготовить отчёт по механике","price":25}'
```

Ошибки возвращаются в формате Problem Details. Типовые статусы — 400 для запроса, 401 для отсутствующей или недействительной учётной записи, 403 для отсутствия прав, 404 для отсутствующего или скрытого заказа и 409 для конфликта состояния, ключа или недостатка средств. Те же ключ и тело возвращают уже созданный заказ или запись леджера. Повтор перехода в текущий статус с тем же участником не дублирует эффекты. После дальнейшего перехода повтор прежней команды может вернуть 409.

## Аудит и результаты

На исходном `main` (`4b55cb9`) уже работали базовые Telegram-сценарии, двойная запись, эскроу, отзывы, ShedLock, Flyway и CI. Базовый `mvn test` прошёл 38 тестов. Аудит подтвердил пробелы в проверке участников, гонки переходов и непоследовательный порядок блокировки счетов. Telegram-витрины передавали Telegram ID в запросы по внутреннему PK и ограничивали объём только после загрузки. Ленту и списки перевели на ограниченные SQL-запросы. Они используют скалярные поля заказа и не разыменовывают LAZY-связи для каждой строки. Подтверждённого N+1 в этих сценариях не обнаружено.

Итоговый локальный `./mvnw -B -ntp clean verify` прошёл **41 модульный и 22 интеграционных теста** без ошибок и пропусков. Покрытие строк пакета кошелька — **86,6% (116 из 134)** при пороге JaCoCo 70%. Тесты проверили реальные блокировки PostgreSQL, откат заказа и outbox, остановку Kafka и Redis, повтор доставки, DLT, авторизацию и Swagger.

### Нагрузочный прогон

Один локальный прогон 31 декабря 2026 года на ARM64 с Colima, 2 vCPU и примерно 2 ГБ памяти, PostgreSQL 16.16, Kafka и Redis. Восемь потоков, 20 сделок прогрева и 200 измеряемых сделок. В каждой сделке шесть REST-команд от создания до выплаты. Сверка виртуальных балансов заказчика и исполнителя прошла.

| Измерение | Результат |
|---|---:|
| Сделки / HTTP-запросы | 200 / 1 200 |
| Длительность и пропускная способность | 13,771 с / 87,14 запроса/с |
| HTTP p50 / p95 / p99 | 39,01 / 294,57 / 435,39 мс |
| Сделка p50 / p95 / p99 | 517,21 / 891,19 / 1 131,71 мс |

```bash
python3 scripts/benchmark.py --threads 8 --deals 200 --warmup 20
```

Скрипт использует локальные учётные данные из окружения и добавляет синтетические записи. Prometheus подтвердил доступность обеих целей сбора, Grafana загрузила дашборд из шести панелей. PostgreSQL подтвердил публикацию всех 880 записей outbox и 1 320 подтверждений обработки уведомлений, включая прогрев.

### PostgreSQL EXPLAIN ANALYZE

PostgreSQL 16.16, `READ COMMITTED`, 100 000 синтетических заказов. Время — `Execution Time` одного прогона, включая накладные расходы измерения и эффект прогрева. Сравнение показывает смену планов на этой выборке.

| Запрос | До V8, мс | С V8, мс | Основной узел после |
|---|---:|---:|---|
| Заказы заказчика | 0,108 | 0,032 | `Index Scan` по заказчику и времени |
| Работы исполнителя | 6,520 | 0,028 | `Index Scan` по исполнителю и времени |
| Лента активных заказов | 4,651 | 0,064 | Частичный индекс публикации и `Index Only Scan` откликов |
| Пакет просроченных заказов | 2,868 | 0,092 | `Index Only Scan` по дедлайну публикации |

Для воспроизведения нужен клиент `psql`. Запускай сценарий на локальной тестовой БД. Он временно блокирует таблицу для сравнения индексов и откатывает изменения.

```bash
PGPASSWORD=jobbot psql -X -h 127.0.0.1 -U jobbot -d jobbot -f scripts/explain.sql
```

### Границы реализации

- Гарантия доставки Kafka — at-least-once. Дедупликация действует по событию и получателю. После отправки в Telegram и до коммита подтверждения остаётся окно возможного дубля.
- Локальный стенд использует один Kafka broker, виртуальные средства, демонстрационные bearer-учётные данные и Telegram-адаптер без отправки. Проверка внешней доставки Telegram и отказоустойчивости кластера остаётся за пределами этого прогона.
- У Telegram один poller с локальным rate limiting. При сбое Redis операции с диалогом приостанавливаются до восстановления, а PostgreSQL остаётся доступен для расчётов. С ростом объёма данных отдельно потребуются политика хранения outbox, процедура повторной обработки DLT и пересмотр конкуренции за общий счёт эскроу.


Для самостоятельного разбора см. [Learning guide](docs/LEARNING_GUIDE.md), [Вопросы к собеседованию](docs/INTERVIEW_QUESTIONS.md) и [исторические ADR](docs/adr).
