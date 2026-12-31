# Как разобрать JobBot перед собеседованием

## 1. Пройди один заказ через оба входа

Начни с REST-методов `create` и `transition`, затем найди `confirm` и `take` в обработчике Telegram. Оба адаптера переводят входные данные в вызовы прикладного слоя. `OrderLifecycleService` выполняет переход, `OrderTransitions` задаёт допустимые рёбра, а кошелёк ведёт проводки. Пакеты объявляют разрешённые зависимости в `package-info.java`. Метод `ApplicationModules.of(...).verify()` проверяет циклы и доступ через объявленные интерфейсы.

- [OrderController](../src/main/java/io/github/shzcdt/jobbot/api/OrderController.java), [OrderDialogCallbackHandler](../src/main/java/io/github/shzcdt/jobbot/bot/handler/callback/OrderDialogCallbackHandler.java), [OrderTransitions](../src/main/java/io/github/shzcdt/jobbot/domain/OrderTransitions.java), [ApplicationModulesTest](../src/test/java/io/github/shzcdt/jobbot/ApplicationModulesTest.java)
- **Упражнение.** Нарисуй цепочки вызовов для публикации и сдачи. Найди, где transport DTO преобразуется в аргументы сервиса, и объясни SRP и инверсию зависимости на примере `TelegramPort`.

## 2. Проверь согласованность статусов и леджера

`OrderRepository.findForUpdate` берёт пессимистичную блокировку заказа в транзакции. `OrderLifecycleService.deliver` и `cancel` проверяют статус и права после захвата строки. Таймауты предварительно выбирают ограниченный список ID и повторно проверяют условия после захвата блокировки. ShedLock ограничивает параллельный запуск задания, а корректность отдельного перехода обеспечивает сама транзакция PostgreSQL.

В `WalletService` найди `holdForOrder`, `commitOrder`, `voidOrder` и `lockAccounts`. Сначала блокируется заказ, затем существующие счета берутся по возрастанию ID. Создание пользовательского счёта защищает частичный уникальный индекс с `ON CONFLICT`. Средства списываются в доступном балансе на этапе исходящего `PENDING`. Завершение фиксирует резерв и создаёт выплату. Возврат переводит резерв в `VOIDED`. Сумма проводок каждой записи равна нулю, что проверяет отложенный триггер PostgreSQL перед коммитом. Один глобальный счёт эскроу упрощает модель за счёт конкуренции за одну строку.

- [OrderLifecycleService](../src/main/java/io/github/shzcdt/jobbot/service/OrderLifecycleService.java), [OrderTimeoutJob](../src/main/java/io/github/shzcdt/jobbot/service/OrderTimeoutJob.java), [WalletService](../src/main/java/io/github/shzcdt/jobbot/wallet/WalletService.java), [JournalEntryRepository](../src/main/java/io/github/shzcdt/jobbot/wallet/JournalEntryRepository.java), [V4](../src/main/resources/db/migration/V4__wallet_escrow_seeds_trigger.sql)
- **Упражнение.** В двух сессиях PostgreSQL заблокируй одну тестовую строку заказа. Объясни, когда второй запрос ждёт и какой статус читает после коммита первой сессии при `READ COMMITTED`. Затем проследи тесты двух одновременных резервов и взаимно исключающих переходов. [CaptureRaceIT](../src/test/java/io/github/shzcdt/jobbot/it/CaptureRaceIT.java), [WalletEscrowIT](../src/test/java/io/github/shzcdt/jobbot/it/WalletEscrowIT.java)

## 3. Различай идемпотентность, уникальность и авторизацию

`OrderService.createDraft(..., requestId)` использует уникальность пары заказчика и ключа. Повтор с изменённой нагрузкой приводит к конфликту. `createAndPublish` объединяет черновик и резерв в одной транзакции. Telegram передаёт тот же UUID из кнопки подтверждения. Пополнение связывает UUID с кошельком и проверяет сумму и описание по существующей операции. Для отзывов запись уникальна по заказу и автору. Перед повтором перехода сервис проверяет участника, а затем проверяет текущий статус.

- [OrderService](../src/main/java/io/github/shzcdt/jobbot/service/OrderService.java), [ReviewService](../src/main/java/io/github/shzcdt/jobbot/service/ReviewService.java), [Миграция ключа заказа](../src/main/resources/db/migration/V10__order_creation_idempotency.sql)
- **Упражнение.** Повтори POST с одним UUID, затем поменяй цену. Смоделируй потерю ответа после коммита и объясни, какие эффекты уже сохранены.

## 4. Читай план запроса и измеряй поведение приложения отдельно

`OrderQueryService` возвращает `Slice`. Запросы задают порядок `created_at DESC, id DESC` и ограничивают число результатов в SQL. Для ленты используется `NOT EXISTS` с индексом откликов. Частичные индексы выбирают только активные статусы для ленты и таймаутов. Скрипт планов сравнивает одну и ту же выборку до и после V8 в откатываемой транзакции.

- [OrderRepository](../src/main/java/io/github/shzcdt/jobbot/repository/OrderRepository.java), [V8](../src/main/resources/db/migration/V8__order_read_indexes.sql), [EXPLAIN fixture](../scripts/explain.sql), [HTTP benchmark](../scripts/benchmark.py)
- **Упражнение.** Найди `Sort`, `Seq Scan`, `Index Scan` и `Index Only Scan`. Сопоставь оценки строк с фактическими и сравни `BUFFERS`. Объясни издержки offset-пагинации, хранения дополнительных индексов и влияние прогрева кеша.

## 5. Проследи событие от транзакции до Telegram

`OrderOutboxWriter.append` синхронно сохраняет версионированный конверт в текущей транзакции. `OutboxRelay.publishNext` берёт готовую запись через `SKIP LOCKED`, сохраняет порядок первых необработанных событий одного заказа и ждёт подтверждения Kafka ограниченное время. При сбое запись планируется на повтор с backoff. При потере подтверждения после записи Kafka повтор сохраняет прежний `eventId`.

`KafkaNotificationConsumer.consume` преобразует сообщение в уведомления. `NotificationDelivery.deliver` резервирует пару `eventId/chatId` и фиксирует её после успешного вызова адаптера. Если доставка одной стороне прошла, повтор после ошибки второй стороны пропустит первую. После исчерпания попыток сообщение уходит в `.DLT`. Если Telegram принял сообщение и процесс упал до коммита подтверждения в PostgreSQL, повторная отправка возможна.

- [OrderOutboxWriter](../src/main/java/io/github/shzcdt/jobbot/eventing/OrderOutboxWriter.java), [OutboxRelay](../src/main/java/io/github/shzcdt/jobbot/eventing/OutboxRelay.java), [NotificationDelivery](../src/main/java/io/github/shzcdt/jobbot/notification/NotificationDelivery.java), [NotificationRetryConfig](../src/main/java/io/github/shzcdt/jobbot/notification/NotificationRetryConfig.java), [KafkaOutboxIT](../src/test/java/io/github/shzcdt/jobbot/it/KafkaOutboxIT.java)
- **Упражнение.** Составь таблицу сбоев до коммита PostgreSQL, после коммита, после принятия Kafka, после отправки Telegram и до записи offset. Для каждого шага укажи, какая сторона повторит операцию и каким ключом защищены эффекты.

## 6. Объясни работу Redis и отказоустойчивость интерфейса

`RedisDialogStateCache.compareAndSet` выполняет Lua-скрипт с проверкой ревизии и записью следующего состояния с TTL. Черновик и шаг имеют общий срок жизни. При отключённом Redis-профиле используется Caffeine. При сетевом сбое в режиме Redis пользователь получает сообщение о временной недоступности диалогов. Операции PostgreSQL продолжают выполняться. Bucket4j применяется внутри одного процесса long polling.

- [RedisDialogStateCache](../src/main/java/io/github/shzcdt/jobbot/bot/state/RedisDialogStateCache.java), [LocalDialogStateCache](../src/main/java/io/github/shzcdt/jobbot/bot/state/LocalDialogStateCache.java), [ChatRateLimiter](../src/main/java/io/github/shzcdt/jobbot/bot/ChatRateLimiter.java), [RedisDialogStateIT](../src/test/java/io/github/shzcdt/jobbot/bot/state/RedisDialogStateIT.java)
- **Упражнение.** Прочитай один снимок дважды и обнови его с первой копией. Предскажи ответ Lua для второй копии. Объясни, какие сценарии при нескольких HTTP-процессах потребовали бы распределённого лимита.

## 7. Разбери REST и операционные метрики

В `ApiSecurityConfig.jobbotSecurity` фильтры Spring Security проверяют bearer-учётные данные и права `MEMBER` или `OPERATOR`. `ApiActor.member` связывает principal с пользователем PostgreSQL. Права на конкретный заказ проверяет сервис. `ApiErrors` отдаёт структурированные ответы для доменных и валидационных ошибок.

Проверь метрики HTTP, HikariCP, длины очереди outbox и скорости повторов. Сопоставь рост `jobbot_outbox_pending` со скоростью публикации при остановке Kafka. Для сравнения прогонов сохраняй конфигурацию стенда, количество потоков, объём прогрева, p95 и результаты сверки баланса.

- [ApiSecurityConfig](../src/main/java/io/github/shzcdt/jobbot/api/ApiSecurityConfig.java), [ApiErrors](../src/main/java/io/github/shzcdt/jobbot/api/ApiErrors.java), [MarketplaceApiIT](../src/test/java/io/github/shzcdt/jobbot/it/MarketplaceApiIT.java), [Grafana](../infra/grafana/dashboards/jobbot.json)
- [Spring Security OAuth2 Resource Server 6.5](https://docs.spring.io/spring-security/reference/6.5/servlet/oauth2/resource-server/opaque-token.html), [springdoc для Spring Boot 3](https://springdoc.org/v2/)
