# Changelog

Формат основан на [Keep a Changelog](https://keepachangelog.com/ru/1.1.0/),
версионирование — [SemVer](https://semver.org/). Проект пока pre-1.0.

## [Unreleased]

### Added
- **Фаза 7 — прод-обвязка**: Dockerfile + docker-compose (PostgreSQL 16 + бот,
  healthcheck, one-command start), раздел «Развёртывание» в README.
- **Фаза 6 — таймауты и throttling**: OrderTimeoutJob (ShedLock 7.12.0, V6 —
  один запуск на кластер): заказ не взят за 24ч → EXPIRED + возврат эскроу;
  работа не принята за 14 дней → авто-принятие + выплата исполнителю.
  Throttling: bucket4j 8.23.0, 10 команд/10 сек на чат. (TimeoutJobIT)
- **Фаза 5 — события и отзывы**: доменные события (Published/Taken/Delivered/
  Completed/Cancelled) публикуются в транзакциях переходов, слушатель уведомлений
  AFTER_COMMIT (матрица уведомлений + кнопки оценки ⭐1–5 после завершения сделки).
  Отзывы: двусторонние, один на сделку от стороны (UNIQUE на уровне БД), только для
  COMPLETED, рейтинг = AVG по цели, `menu:profile` (баланс + рейтинг).
  Spring Modulith starter-core 1.4.14. Персистентный реестр публикаций — future work
  (линия Modulith 1.4.x имеет другую схему реестра). (PR #9, ADR-0005)
- **Фаза 4 — кошелёк-эскроу**: леджер двойной записи (accounts / journal_entries /
  postings, V3+V4), WalletService (topUp / hold / commit / void) с идемпотентностью
  по ключам Stripe-паттерна, FOR UPDATE в отсортированном по id порядке,
  deferred-триггер суммы проводок = 0, эскроу интегрирован в жизненный цикл
  (publish→hold, approve→commit, cancel→void, недостаток средств откатывает
  публикацию), JaCoCo ≥70% на wallet. 7 интеграционных тестов в Testcontainers,
  включая гонку холдов. (PR #7, ADR-0004)
- **Фаза 3 — жизненный цикл заказа**: карта переходов `OrderTransitions`
  (единый источник правды), `OrderLifecycleService` (publish / capture / startWork /
  deliver / approve / cancel), атомарный захват заказа
  (`UPDATE ... WHERE status='PUBLISHED'` — гонка «двое взяли один заказ» невозможна),
  аудит переходов `order_status_history` (V2, в той же транзакции),
  дедлайны: 24ч на отклик (publish) и 14 дней авто-approve (deliver, как у Upwork).
  Бот: полный флоу сделки (Взять → Начать → Сдать → Принять), лента доступных
  заказов, «мои заказы / мои работы». `CaptureRaceIT` — настоящая гонка двух
  исполнителей в Testcontainers: ровно один побеждает. (PR #3, ADR-0003)
- **Фаза 2 — бот-слой**: `TelegramFacade` (единственная точка входа; типы
  `org.telegram.*` не покидают пакет `bot/`), FSM на enum + хендлер-на-состояние,
  диалог создания заказа, callback-реестр по префиксам с проверкой коллизий,
  роли CUSTOMER/EXECUTOR, `TelegramPort` (OkHttp-адаптер / Noop для тестов),
  12 юнит-тестов включая end-to-end с мок-сендером. (PR #2)
- **Фаза 1 — домен**: V1-миграция (users / orders / responses / executor_profiles),
  `OrderStatus` (9 статусов), Spring Data репозитории, `DomainSchemaIT`. (PR #1, ADR-0002)
- **Фаза 0 — скелет**: Spring Boot 3.5.16 / Java 21 / PostgreSQL 16 / Flyway,
  telegrambots 10.4.0 (BOM + longpolling starter), CI (GitHub Actions),
  Maven Wrapper, MIT, ADR-0001.

### Fixed
- `current_role` — зарезервированное слово PostgreSQL, колонка переименована
  в `active_role` (поймано Testcontainers-IT в CI).
- `@Enumerated(STRING)` для enum-колонок истории (валидация схемы поймала
  дефолтный ORDINAL → smallint).
- `mvnw` без бита исполнения ломал CI (`Permission denied`).
