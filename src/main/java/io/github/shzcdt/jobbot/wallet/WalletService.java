package io.github.shzcdt.jobbot.wallet;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Кошелёк-леджер (ADR-0004): единственная точка входа для денег.
 *
 * Гарантии:
 * - идемпотентность всех операций по ключу (паттерн Stripe): повторный вызов
 *   возвращает существующую entry, дублей нет;
 * - FOR UPDATE на все аккаунты проводки в отсортированном по id порядке
 *   (профилактика deadlock), доступность проверяется под блокировкой;
 * - сумма проводок каждой entry = 0 (fail-fast здесь + deferred-триггер V4);
 * - эскроу: hold (PENDING) → commit | void (guarded-флипы, терминальны).
 *
 * Вызывается из OrderLifecycleService в той же транзакции перехода (ADR-0004 п.8):
 * ошибка кошелька откатывает переход статуса целиком.
 */
@Service
public class WalletService {

    private final AccountRepository accounts;
    private final JournalEntryRepository entries;
    private final PostingRepository postings;

    public WalletService(AccountRepository accounts, JournalEntryRepository entries, PostingRepository postings) {
        this.accounts = accounts;
        this.entries = entries;
        this.postings = postings;
    }

    /** Пополнение (виртуальное): CASH_BOOK −X → пользователь +X. Ключ — UUID. */
    @Transactional
    public JournalEntryEntity topUp(UserEntity user, BigDecimal amount, String description) {
        requirePositive(amount);
        String key = "topup:" + UUID.randomUUID();
        AccountEntity cashBook = lockSystemAccount(AccountKind.CASH_BOOK);
        AccountEntity userAccount = lockOrCreateUserAccount(user);
        return insertEntry(key, null, JournalEntryStatus.COMMITTED, description,
                List.of(new Pair(cashBook, amount.negate()), new Pair(userAccount, amount)));
    }

    /**
     * Эскроу-холд цены заказа (publish): заказчик −X → ESCROW +X, entry PENDING.
     * При нехватке средств — InsufficientFundsException, холда нет.
     * Идемпотентно: ключ hold:order:{id}.
     */
    @Transactional
    public JournalEntryEntity holdForOrder(OrderEntity order, UserEntity customer, BigDecimal price) {
        requirePositive(price);
        String key = holdKey(order.getId());
        Optional<JournalEntryEntity> existing = entries.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return existing.get(); // повторный publish того же заказа — уже захолджено
        }
        AccountEntity customerAccount = lockOrCreateUserAccount(customer);
        AccountEntity escrow = lockSystemAccount(AccountKind.ESCROW);

        BigDecimal available = entries.availableBalance(customerAccount.getId());
        if (available.compareTo(price) < 0) {
            throw new InsufficientFundsException(
                    "Недостаточно средств: доступно %s ₽, нужно %s ₽".formatted(
                            available.toPlainString(), price.toPlainString()));
        }
        return insertEntry(key, order, JournalEntryStatus.PENDING,
                "Эскроу-бронь заказа #%s".formatted(order.getId()),
                List.of(new Pair(customerAccount, price.negate()), new Pair(escrow, price)));
    }

    /**
     * Финализация при approve: флип hold → COMMITTED + новая entry
     * ESCROW −X → исполнитель +X (COMMITTED). Идемпотентно: commit:order:{id}.
     */
    @Transactional
    public void commitOrder(OrderEntity order, UserEntity executor, BigDecimal price) {
        String key = commitKey(order.getId());
        if (entries.findByIdempotencyKey(key).isPresent()) {
            return; // повторный approve — деньги уже переведены
        }
        JournalEntryEntity hold = entries.findByIdempotencyKey(holdKey(order.getId()))
                .orElseThrow(() -> new IllegalStateException("Нет эскроу-брони у заказа #" + order.getId()));

        AccountEntity escrow = lockSystemAccount(AccountKind.ESCROW);
        AccountEntity executorAccount = lockOrCreateUserAccount(executor);

        if (entries.flipStatus(hold.getId(), JournalEntryStatus.COMMITTED) == 0) {
            throw new IllegalStateException("Эскроу-бронь заказа #%s уже финализирована".formatted(order.getId()));
        }
        insertEntry(key, order, JournalEntryStatus.COMMITTED,
                "Выплата по заказу #%s".formatted(order.getId()),
                List.of(new Pair(escrow, price.negate()), new Pair(executorAccount, price)));
    }

    /**
     * Возврат при cancel/EXPIRED: флип hold → VOIDED (деньги возвращаются заказчику).
     * Идемпотентный no-op, если брони нет (отмена DRAFT) или уже VOIDED.
     */
    @Transactional
    public void voidOrder(Long orderId) {
        Optional<JournalEntryEntity> hold = entries.findByIdempotencyKey(holdKey(orderId));
        if (hold.isEmpty()) {
            return; // брони не было (отмена до publish)
        }
        JournalEntryEntity entry = hold.get();
        if (entry.getStatus() != JournalEntryStatus.PENDING) {
            return; // уже COMMITTED (approve) или VOIDED — деньгами не двигаем
        }
        entries.flipStatus(entry.getId(), JournalEntryStatus.VOIDED);
    }

    /** Доступный баланс пользователя (для бота: «💰 Мой баланс»). */
    @Transactional(readOnly = true)
    public BigDecimal availableOf(UserEntity user) {
        return accounts.findByOwnerId(user.getId())
                .map(account -> entries.availableBalance(account.getId()))
                .orElse(BigDecimal.ZERO);
    }

    // ---------- инфраструктура ----------

    private AccountEntity lockSystemAccount(AccountKind kind) {
        return accounts.findByKind(kind)
                .map(AccountEntity::getId)
                .flatMap(accounts::findByIdForUpdate)
                .orElseThrow(() -> new IllegalStateException("Системный аккаунт %s не найден — накатана ли V4?".formatted(kind)));
    }

    private AccountEntity lockOrCreateUserAccount(UserEntity user) {
        AccountEntity account = accounts.findByOwnerId(user.getId()).orElse(null);
        if (account == null) {
            // ленивое создание в той же транзакции (ADR-0004 п.2)
            AccountEntity created = accounts.save(new AccountEntity(user, AccountKind.USER));
            // уникальный индекс защитит от параллельного создания
            accounts.flush();
            return created;
        }
        return accounts.findByIdForUpdate(account.getId()).orElseThrow();
    }

    private JournalEntryEntity insertEntry(String key, OrderEntity order, JournalEntryStatus status,
                                           String description, List<Pair> pairs) {
        // deadlock-профилактика: блокируем аккаунты по возрастанию id (ADR-0004 п.5)
        List<AccountEntity> locked = pairs.stream()
                .map(Pair::account)
                .sorted(Comparator.comparing(AccountEntity::getId))
                .map(a -> accounts.findByIdForUpdate(a.getId()).orElseThrow())
                .toList();

        // fail-fast: сумма проводок = 0 (дублирует deferred-триггер V4)
        BigDecimal sum = pairs.stream().map(Pair::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.signum() != 0) {
            throw new IllegalStateException("Проводка не сходится в ноль: %s".formatted(sum.toPlainString()));
        }

        JournalEntryEntity entry = entries.save(new JournalEntryEntity(order, key, status, description));
        for (Pair pair : pairs) {
            postings.save(new PostingEntity(entry, pair.account(), pair.amount()));
        }
        return entry;
    }

    private void requirePositive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Сумма должна быть положительной");
        }
    }

    static String holdKey(Long orderId) {
        return "hold:order:" + orderId;
    }

    static String commitKey(Long orderId) {
        return "commit:order:" + orderId;
    }

    private record Pair(AccountEntity account, BigDecimal amount) {
    }
}
