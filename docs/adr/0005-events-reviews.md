# ADR-0005: Доменные события, нотификации и отзывы (Фаза 5)

- Дата: 2026-12-06
- Статус: Accepted

## Контекст

Фазы 1–4 дали полный жизненный цикл заказа с эскроу-леджером (ADR-0003, ADR-0004), но
бот узнаёт о событиях сделки только из возвращаемого значения вызовов сервиса —
связность «сервис → нотификация» прямая, расширение (джобы фазы 6, будущий рейтинг)
требовало бы влезать в `OrderLifecycleService` при каждом новом потребителе.
Базис уже зафиксирован ADR-0001 п.5: Spring `@TransactionalEventListener` (AFTER_COMMIT)
+ Spring Modulith (BOM **2.0.10**, `dependencyManagement` в pom уже подключён), Kafka
и outbox — future work. Ловушки и критерии выбора событий описаны в architecture-map
разделе 7, правила отзывов — разделе 8. Этот ADR детализирует события и отзывы до
уровня, по которому пишутся миграции V5/V6 (миграции forward-only, ADR-0002 п. Последствия;
код событий/отзывов — отдельные PR фазы 5).

## Решения

### Часть 1. Доменные события

1. **Реестр событий v1** — иммутабельные record'ы, публикуются **внутри транзакции
   перехода** (до commit, тем же методом сервиса, что смена статуса, холд и аудит —
   тогда реестр Modulith пишет запись той же транзакцией и at-least-once честен):

   | Событие | Поля | Момент публикации |
   |---|---|---|
   | `OrderPublishedEvent` | `orderId`, `customerId`, `price` | в `publish` после hold и `setStatus(PUBLISHED)` |
   | `OrderTakenEvent` | `orderId`, `customerId`, `executorId` | в `capture` после атомарного UPDATE (только если `updated == 1`) |
   | `OrderDeliveredEvent` | `orderId`, `customerId`, `executorId` | в `deliver` |
   | `OrderCompletedEvent` | `orderId`, `customerId`, `executorId` | в `approve` после commit эскроу |
   | `OrderCancelledEvent` | `orderId`, `customerId`, `executorId` (nullable — заказ можно отменить до захвата) | в `cancel` |
   | `OrderExpiredEvent` | `orderId`, `customerId` | заготовка фазы 6; в фазе 5 никто не публикует и не слушает |

   `executorChatId` и прочие Telegram-данные в события **не входят**: событие — доменное,
   оно несёт только ID (см. решение 2). Всё Telegram-специфичное (в т.ч. chat id из
   `users.telegram_id`) достаёт слушатель.

2. **Пакет — `domain/events/`** (не корневой `events/`). События — часть доменного
   языка («заказ опубликован», «заказ сдан»), а не инфраструктурная прослойка уровня
   `wallet/` (там модульность по границе сервиса, здесь — записи-данные домена).
   Подпакет `domain/events/` не захламляет корень `domain/` и даёт Modulith естественную
   границу модуля, если позже включим верификацию архитектуры.

3. **Публикация и слушатели**: `ApplicationEventPublisher` внутри `@Transactional`
   методов `OrderLifecycleService`; слушатели — `@TransactionalEventListener(phase =
   AFTER_COMMIT)` (по умолчанию). Ловушки — дословно из architecture-map раздел 7:

   > Ловушки AFTER_COMMIT [док+сообщ]: транзакция уже закрыта → в слушателе
   > `@Transactional(REQUIRES_NEW)`; в событие передавать **ID, не сущности**
   > (LazyInitializationException); `@Async` снимает транзакционные гарантии.

   То есть: события несут `Long`-ID и `BigDecimal price`, никогда `OrderEntity`;
   слушатель-уведомлятор пишет Telegram-вызовы в `REQUIRES_NEW`-транзакции (или без неё —
   v1 решит реализация, правило одно: ничего после commit не падает вместе с
   основной транзакцией); `@Async` не используем.

4. **Spring Modulith — персистентный реестр публикаций**: зависимости
   `spring-modulith-starter-core` и `spring-modulith-events-jpa`
   (версии — из `spring-modulith-bom` 2.0.10, уже в pom dependencyManagement).
   Реестр пишет строку на каждое (событие × слушатель) **в исходной бизнес-транзакции**;
   при падении слушателя запись остаётся незавершённой и событие доставляется повторно
   (at-least-once — слушатели обязаны быть идемпотентны, как переходы статусов, ADR-0003 п.7).
   По документации Modulith:

   > "On event publication, it finds out about the transactional event listeners that
   > will get the event delivered and writes entries for each of them … into an event
   > publication log as part of the original business transaction."
   > "In case the listener fails, the log entry stays untouched so that retry mechanisms
   > can be deployed depending on the application's needs."

   **Кто дораздаёт после рестарта**: сам Modulith — включаем
   `spring.modulith.events.republish-outstanding-events-on-restart=true`
   («Automatic re-publication of the events can be enabled via the … property», docs);
   для ручного вмешательства — бины `IncompleteEventPublications` /
   `FailedEventPublications` (`resubmitIncompletePublications` / `resubmit`).

5. **Схема `event_publication` — миграция V5**. Modulith сам таблицы не создаёт при
   JPA-варианте (`ddl-auto: validate` — таблица должна существовать к старту).
   DDL списан из официального репозитория spring-modulith, ветка **2.0.x**:
   `spring-modulith-events-jdbc/…/schemas/v2/schema-postgresql.sql` (v2 — потому что
   в 2.0.x энтити `JpaEventPublication` уже содержит колонки статусов повторной раздачи:
   `status`, `completion_attempts`, `last_resubmission_date`; v1-схема без них не пройдёт
   `validate`). Имя таблицы — `EVENT_PUBLICATION` из `@Table`, в PostgreSQL после
   Spring `PhysicalNamingStrategy` это `event_publication`. Дословная документация
   колонок не даёт — даёт DDL-файл; **сверить при реализации**: если `validate` после
   подключения `spring-modulith-events-jpa` потребует расхождение, правим V5 forward-миграцией,
   не молча (так же, как ADR-0004 V3→V4).

   ```sql
   -- V5__event_publication.sql
   -- Персистентный реестр публикаций Spring Modulith (ADR-0005 п.4).
   -- DDL сверен с веткой 2.0.x официального репозитория
   -- (schema-postgresql.sql v2 + JpaEventPublication); Hibernate ddl-auto: validate.
   -- Modulith пишет и завершает записи сам (spring-modulith-events-jpa); Flyway только
   -- создаёт таблицу и индексы. Идентификаторы и типы изменять нельзя.

   CREATE TABLE event_publication
   (
     id                     UUID NOT NULL,
     listener_id            TEXT NOT NULL,
     event_type             TEXT NOT NULL,
     serialized_event       TEXT NOT NULL,
     publication_date       TIMESTAMP WITH TIME ZONE NOT NULL,
     completion_date        TIMESTAMP WITH TIME ZONE,
     status                 TEXT,
     completion_attempts    INT,
     last_resubmission_date TIMESTAMP WITH TIME ZONE,
     PRIMARY KEY (id)
   );

   CREATE INDEX event_publication_serialized_event_hash_idx
       ON event_publication USING hash (serialized_event);
   CREATE INDEX event_publication_by_completion_date_idx
       ON event_publication (completion_date);
   ```

   Удалением завершённых записей (housekeeping) в v1 не занимаемся — объём событий
   маркетплейса студзаданий ничтожен; archiving API Modulith — future work.

6. **Матрица уведомлений** (событие → кому по `telegram_id` → черновик текста).
   Слушатель-уведомлятор `NotificationListener` живёт в пакете **`bot/`**:
   единственный, кто знает про `TelegramPort` (изоляция `org.telegram.*` — ADR-0001 п.4),
   поэтому только он может превратить доменное событие в сообщение; сервисный и доменный
   слои о существовании Telegram не знают.

   | Событие | Кому | Текст (черновик) |
   |---|---|---|
   | `OrderPublishedEvent` | заказчику | «📢 Заказ «{title}» опубликован. Из {price} забронировано на эскроу. На отклики 24 часа.» |
   | `OrderTakenEvent` | заказчику | «🙋 Исполнитель найден! Заказ «{title}» взят в работу. Свяжитесь при необходимости.» |
   | `OrderDeliveredEvent` | заказчику | «📦 Работа по заказу «{title}» сдана. Проверь и одобри (авто-одобрение через 14 дней).» |
   | `OrderCompletedEvent` | обоим | заказчику: «✅ Сделка по «{title}» завершена. Оцени исполнителя: /rate» ; исполнителю: «✅ Работа принята! {price} зачислено на твой кошелёк.» |
   | `OrderCancelledEvent` | исполнителю (если был), иначе заказчику | исполнителю: «❌ Заказ «{title}» отменён заказчиком.» ; заказчику: «❌ Заказ «{title}» отменён, {price} разблокировано.» |
   | `OrderExpiredEvent` | заказчику | «⏳ Заказ «{title}» не был взят за 24 часа и снят с публикации, {price} разблокировано.» (фаза 6) |

   Идемпотентность: at-least-once допускает повторное сообщение — пользовательский
   дубликат «работа сдана» приемлем; усиление (дедуп по event_publication id) — future work.

### Часть 2. Отзывы (reviews)

7. **Таблица reviews — миграция V6** (V5 занят реестром событий, части ADR не
   конкурируют за номер):

   ```sql
   -- V6__reviews.sql
   -- Двусторонние отзывы на завершённые сделки (ADR-0005 п.7–8; architecture-map раздел 8).
   CREATE TABLE reviews (
       id         BIGSERIAL   PRIMARY KEY,
       order_id   BIGINT      NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
       author_id  BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
       target_id  BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
       rating     SMALLINT    NOT NULL CHECK (rating BETWEEN 1 AND 5),
       body       TEXT,
       created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
       -- один отзыв на заказ от одной стороны (как у Fiverr, architecture-map раздел 8)
       CONSTRAINT uq_review_order_author UNIQUE (order_id, author_id),
       -- автор оценивает оппонента сделки, а не третье лицо
       CONSTRAINT ck_review_participant
           CHECK (author_id <> target_id)
   );

   CREATE INDEX idx_reviews_target ON reviews (target_id, rating);
   ```

   Правила (enforce в `ReviewService`, не только БД):
   - отзыв можно оставить **только на заказ в статусе COMPLETED** — проверка в сервисе
     (статус — `VARCHAR(20)`, CHECK в SQL не выражает; тот же принцип, что переходы
     ADR-0003 и денежные инварианты ADR-0004);
   - **двусторонность**: заказчик оценивает исполнителя (`target = executor`), исполнитель
     — заказчика (`target = customer`); чужой `target_id` сервис отклоняет;
   - **«слепые» отзывы** (не виден чужой отзыв, пока не оставил свой — фича Fiverr):
     в v1 — правило, не код: запрос «отзывы заказа» возвращает чужой отзыв только
     автору своего; включение как жёсткой фичи UI — future work (архитектурно ничего
     не мешает — фильтр на чтении).

8. **Рейтинг v1 = `AVG(rating)` по `target_id`** с индексом `idx_reviews_target` —
   «просто и честно» (architecture-map раздел 8); денормализация `rating_sum/rating_count`
   в профиль той же транзакцией + reconciliation-джоба — **future work** (отдельный ADR,
   по образцу ADR-0004 п.7). Команда/кнопка профиля показывает средний балл и число отзывов.

9. **Бот-флоу**: после COMPLETED (пуш из матрицы решения 6) заказчику и исполнителю
   доступны кнопки 1–5 звёзд: callback `review:{orderId}:{rating}` (формат
   `review:<orderId>:<rating>`, rating 1..5 — валидируется сервисом). Повторное нажатие
   упирается в `UNIQUE(order_id, author_id)` → пользователю «Отзыв уже оставлен».

10. **Обязательные тесты** (юнит + Testcontainers-IT по образцу CaptureRaceIT):
    1. **уникальность**: второй отзыв того же автора на тот же заказ отклоняется БД
       (constraint `uq_review_order_author`) — IT: вставка-дубль падает на commit;
    2. отзыв на не-COMPLETED заказ отклонён сервисом (`IllegalStateException`),
       в БД строки нет;
    3. **двусторонность**: заказчик и исполнитель оба оставляют отзыв на один COMPLETED
       заказ (2 строки, разные author/target); третье лицо / неверный target отклонены;
    4. **рейтинг = AVG**: после нескольких отзывов `getRating(target)` равен точному
       среднему; отзыв с rating вне 1..5 отклоняется CHECK-ом БД;
    5. события: publish/approve внутри `@Transactional` порождают `OrderPublishedEvent` /
       `OrderCompletedEvent`, слушатель AFTER_COMMIT не выполняется при откате транзакции
       (то есть событие «дожило» только после commit); дубль-доставка реестром Modulith
       не создаёт дубль-эффекта (идемпотентность слушателя).

## Последствия

- Миграции V5 (`event_publication`) и V6 (`reviews`) — точные DDL выше; forward-only,
  редактирование V1–V4 запрещено (ADR-0002).
- Схема `event_publication` списана с официального DDL ветки 2.0.x, но не процитирована
  дословно из справочника (docs колонки не публикуют) — **сверить при реализации** первым
  же `mvn verify` с `ddl-auto: validate`; расхождение = forward-миграция + апдейт ADR, не молча
  (принцип ADR-0001 п. Последствия про Modulith).
- Слушатели at-least-once → обязаны быть идемпотентны; дубль-сообщения в Telegram
  на масштабе v1 приемлемы, дедуп — future work.
- «Слепые» отзывы в v1 — правило чтения, не enforcement; жёсткая фича UI — future work.
- Денормализация рейтинга и reconciliation — future work (отдельный ADR), как и
  outbox + Kafka (ADR-0001 п.5).
- `OrderExpiredEvent` в фазе 5 — только record и строка матрицы; публикация появится
  вместе с таймаут-джобой фазы 6 (ShedLock), миграций не потребует.

---

## Реализационные заметки (фаза 5, добавлено при коде)

- **Персистентный реестр публикаций (решение 5) отложен в future work**: схема
  `event_publication` в ADR списана с ветки 2.0.x Modulith, а проект живёт на 1.4.14
  (линия Boot 3.5 — см. ADR-0001 п.5); энтити реестра в 1.4.x отличается. В v1 —
  чистые `@TransactionalEventListener(AFTER_COMMIT)` без персистенции: потерянное
  уведомление неприятно, но не теряет денег (деньги — в транзакции перехода, не в слушателе).
  Миграция реестра вернётся вместе с обновлением на Modulith 2.x.
- **Нумерация**: V5 = reviews (миграция event_publication отложена вместе с реестром).
- **Кнопки оценки** (п.9) добавлены в завершающие уведомления `NotificationListener`.
