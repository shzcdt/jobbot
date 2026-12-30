package io.github.shzcdt.jobbot.wallet;

import io.github.shzcdt.jobbot.domain.OrderEntity;
import io.github.shzcdt.jobbot.domain.UserEntity;
import java.math.BigDecimal;
import java.math.RoundingMode;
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

    /** Совместимый вызов для разового виртуального пополнения. */
    @Transactional
    public JournalEntryEntity topUp(UserEntity user, BigDecimal amount, String description) {
        return topUp(user, amount, description, UUID.randomUUID());
    }

    /** Клиент повторяет запрос с тем же ключом в пределах кошелька пользователя. */
    @Transactional
    public JournalEntryEntity topUp(UserEntity user, BigDecimal amount, String description, UUID requestId) {
        requirePositive(amount);
        String key = "topup:" + user.getId() + ":" + java.util.Objects.requireNonNull(requestId);
        AccountEntity cashBook = systemAccount(AccountKind.CASH_BOOK);
        AccountEntity userAccount = userAccount(user);
        lockAccounts(cashBook, userAccount);
        Optional<JournalEntryEntity> previous = entries.findByIdempotencyKey(key);
        if (previous.isPresent()) {
            BigDecimal posted = postings.amountFor(previous.get().getId(), userAccount.getId());
            if (posted.compareTo(amount) != 0
                    || !java.util.Objects.equals(previous.get().getDescription(), description)) {
                throw new IllegalStateException("Ключ пополнения уже использован для другого запроса");
            }
            return previous.get();
        }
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
        AccountEntity customerAccount = userAccount(customer);
        AccountEntity escrow = systemAccount(AccountKind.ESCROW);
        lockAccounts(customerAccount, escrow);
        Optional<JournalEntryEntity> existing = entries.findByIdempotencyKey(key);
        if (existing.isPresent()) {
            return existing.get(); // повторный publish того же заказа — уже захолджено
        }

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
        requirePositive(price);
        AccountEntity escrow = systemAccount(AccountKind.ESCROW);
        AccountEntity executorAccount = userAccount(executor);
        lockAccounts(escrow, executorAccount);
        if (entries.findByIdempotencyKey(key).isPresent()) {
            return; // повторный approve — деньги уже переведены
        }
        JournalEntryEntity hold = entries.findByIdempotencyKey(holdKey(order.getId()))
                .orElseThrow(() -> new IllegalStateException("Нет эскроу-брони у заказа #" + order.getId()));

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
        lockAccounts(systemAccount(AccountKind.ESCROW));
        Optional<JournalEntryEntity> hold = entries.findByIdempotencyKey(holdKey(orderId));
        if (hold.isEmpty()) {
            return; // брони не было (отмена до publish)
        }
        JournalEntryEntity entry = hold.get();
        if (entry.getStatus() != JournalEntryStatus.PENDING) {
            return;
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

    private AccountEntity systemAccount(AccountKind kind) {
        return accounts.findByKind(kind)
                .orElseThrow(() -> new IllegalStateException("Системный аккаунт отсутствует: " + kind));
    }

    private AccountEntity userAccount(UserEntity user) {
        return accounts.findByOwnerId(user.getId()).orElseGet(() -> {
            accounts.ensureUserAccount(user.getId());
            return accounts.findByOwnerId(user.getId()).orElseThrow();
        });
    }

    private void lockAccounts(AccountEntity... participants) {
        List.of(participants).stream()
                .map(AccountEntity::getId)
                .sorted(Comparator.naturalOrder())
                .forEach(id -> accounts.findByIdForUpdate(id).orElseThrow());
    }

    private JournalEntryEntity insertEntry(String key, OrderEntity order, JournalEntryStatus status,
                                           String description, List<Pair> pairs) {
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
        try {
            if (amount.setScale(4, RoundingMode.UNNECESSARY).precision() > 19) {
                throw new IllegalArgumentException("Сумма превышает допустимый диапазон");
            }
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("Допустимо не более четырёх знаков после запятой", e);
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
