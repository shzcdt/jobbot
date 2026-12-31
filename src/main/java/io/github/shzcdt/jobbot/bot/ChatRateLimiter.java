package io.github.shzcdt.jobbot.bot;

import io.github.shzcdt.jobbot.bot.dto.BotUpdate;
import java.time.Duration;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import org.springframework.stereotype.Component;

/**
 * Throttling входящих команд: bucket4j, свой bucket на чат (architecture-map раздел 9).
 * Лимит v1: 10 команд за 10 секунд на пользователя — спам-защита, обычный пользователь
 * не превышает. Тихо отбрасываем лишние апдейты (бот не обязан отвечать на флуд).
 */
@Component
public class ChatRateLimiter {

    private final Cache<Long, Bucket> buckets;
    private final int capacity;
    private final Duration refillPeriod;

    public ChatRateLimiter() {
        this(10, Duration.ofSeconds(10));
    }

    /** Тестовый конструктор с настраиваемыми лимитами. */
    ChatRateLimiter(int capacity, Duration refillPeriod) {
        this.capacity = capacity;
        this.refillPeriod = refillPeriod;
        this.buckets = Caffeine.newBuilder().expireAfterAccess(refillPeriod.multipliedBy(2))
                .maximumSize(50_000).build();
    }

    public boolean tryAcquire(Long chatId) {
        return bucketFor(chatId).tryConsume(1);
    }

    /** Удобная обёртка: пропустить апдейт через лимитер. */
    public boolean allows(BotUpdate update) {
        return tryAcquire(update.chatId());
    }

    private Bucket bucketFor(Long chatId) {
        return buckets.get(chatId, id -> Bucket.builder()
                .addLimit(limit -> limit.capacity(capacity).refillIntervally(capacity, refillPeriod))
                .build());
    }
}
