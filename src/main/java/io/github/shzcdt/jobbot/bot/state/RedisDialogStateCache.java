package io.github.shzcdt.jobbot.bot.state;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "jobbot.dialog.redis-enabled", havingValue = "true")
class RedisDialogStateCache implements DialogStateCache {

    private static final RedisScript<Long> COMPARE_AND_SET = RedisScript.of("""
            local current = redis.call('GET', KEYS[1])
            if not current or cjson.decode(current).revision ~= ARGV[1] then
                return 0
            end
            if ARGV[2] == '' then
                redis.call('DEL', KEYS[1])
            else
                redis.call('PSETEX', KEYS[1], ARGV[3], ARGV[2])
            end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final Duration ttl;

    RedisDialogStateCache(StringRedisTemplate redis, ObjectMapper mapper,
                          @Value("${jobbot.dialog.ttl:PT30M}") Duration ttl) {
        if (ttl.toMillis() < 1) {
            throw new IllegalArgumentException("Dialog TTL must be at least one millisecond");
        }
        this.redis = redis;
        this.mapper = mapper;
        this.ttl = ttl;
    }

    @Override
    public DialogSnapshot snapshot(Long userId) {
        String value = execute(() -> redis.opsForValue().get(key(userId)));
        if (value == null) {
            return null;
        }
        try {
            return mapper.readValue(value, DialogSnapshot.class);
        } catch (JsonProcessingException e) {
            throw DialogStateException.unavailable(e);
        }
    }

    @Override
    public void put(Long userId, DialogSnapshot snapshot) {
        String value = encode(snapshot);
        execute(() -> {
            redis.opsForValue().set(key(userId), value, ttl);
            return null;
        });
    }

    @Override
    public boolean compareAndSet(Long userId, DialogSnapshot expected, DialogSnapshot replacement) {
        String value = replacement == null ? "" : encode(replacement);
        Long result = execute(() -> redis.execute(COMPARE_AND_SET, List.of(key(userId)),
                expected.revision().toString(), value, Long.toString(ttl.toMillis())));
        return Long.valueOf(1).equals(result);
    }

    @Override
    public void clearDialog(Long userId) {
        execute(() -> redis.delete(key(userId)));
    }

    private String encode(DialogSnapshot snapshot) {
        try {
            return mapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            throw DialogStateException.unavailable(e);
        }
    }

    private <T> T execute(Supplier<T> command) {
        try {
            return command.get();
        } catch (DataAccessException e) {
            throw DialogStateException.unavailable(e);
        }
    }

    private String key(Long userId) {
        return "jobbot:dialog:v1:" + userId;
    }
}
