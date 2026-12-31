package io.github.shzcdt.jobbot.bot.state;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "jobbot.dialog.redis-enabled", havingValue = "false", matchIfMissing = true)
public class LocalDialogStateCache implements DialogStateCache {

    private final Cache<Long, DialogSnapshot> dialogs;

    public LocalDialogStateCache(@Value("${jobbot.dialog.ttl:PT30M}") Duration ttl) {
        dialogs = Caffeine.newBuilder().maximumSize(10_000).expireAfterWrite(ttl).build();
    }

    @Override
    public DialogSnapshot snapshot(Long userId) {
        return dialogs.getIfPresent(userId);
    }

    @Override
    public void put(Long userId, DialogSnapshot snapshot) {
        dialogs.put(userId, snapshot);
    }

    @Override
    public boolean compareAndSet(Long userId, DialogSnapshot expected, DialogSnapshot replacement) {
        var changed = new AtomicBoolean();
        dialogs.asMap().computeIfPresent(userId, (key, current) -> {
            if (!current.revision().equals(expected.revision())) {
                return current;
            }
            changed.set(true);
            return replacement;
        });
        return changed.get();
    }

    @Override
    public void clearDialog(Long userId) {
        dialogs.invalidate(userId);
    }
}
