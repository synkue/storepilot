package com.storepilot.common.redis;

import com.storepilot.common.exception.BizException;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Redis 统一封装：
 * - 缓存 / 计数 / 队列 / 分布式锁
 * - Redis 不可用时根据 storepilot.redis.fallback 降级（memory：内存缓存 + 本地锁；strict：抛出明确错误）
 * - 降级只影响缓存与协调能力，业务数据一致性由数据库事务与行锁保证
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RedisService {

    private final StringRedisTemplate redis;

    @Value("${storepilot.redis.fallback:memory}")
    private String fallbackMode;

    private final Map<String, MemValue> memory = new ConcurrentHashMap<>();
    private final Map<String, MemCounter> counters = new ConcurrentHashMap<>();
    private final Map<String, Deque<String>> queues = new ConcurrentHashMap<>();
    private final Map<String, ReentrantLock> localLocks = new ConcurrentHashMap<>();
    private volatile long lastWarnAt = 0L;
    private volatile boolean available = true;

    private record MemValue(String value, long expireAt) {}
    private static class MemCounter {
        long value;
        long expireAt;
    }

    private void warnDegrade(String op, Exception e) {
        available = false;
        long now = System.currentTimeMillis();
        if (now - lastWarnAt > 10_000) {
            lastWarnAt = now;
            log.warn("Redis 不可用，操作 [{}] 进入降级模式({}): {}", op, fallbackMode, e.getMessage());
        }
    }

    private void onSuccess() {
        if (!available) {
            available = true;
            log.info("Redis 连接已恢复");
        }
    }

    private boolean strict() {
        return "strict".equalsIgnoreCase(fallbackMode);
    }

    public boolean isAvailable() {
        try {
            String pong = redis.getConnectionFactory() == null ? null : redis.getConnectionFactory().getConnection().ping();
            onSuccess();
            return pong != null;
        } catch (Exception e) {
            warnDegrade("ping", e);
            return false;
        }
    }

    public String get(String key) {
        try {
            String v = redis.opsForValue().get(key);
            onSuccess();
            return v;
        } catch (Exception e) {
            warnDegrade("get", e);
            if (strict()) throw new BizException(50300, 503, "缓存服务暂不可用，请稍后重试");
            MemValue mv = memory.get(key);
            if (mv == null) return null;
            if (mv.expireAt > 0 && mv.expireAt < System.currentTimeMillis()) {
                memory.remove(key);
                return null;
            }
            return mv.value;
        }
    }

    public void set(String key, String value, long ttlSeconds) {
        try {
            if (ttlSeconds > 0) {
                redis.opsForValue().set(key, value, Duration.ofSeconds(ttlSeconds));
            } else {
                redis.opsForValue().set(key, value);
            }
            onSuccess();
            return;
        } catch (Exception e) {
            warnDegrade("set", e);
            if (strict()) throw new BizException(50300, 503, "缓存服务暂不可用，请稍后重试");
        }
        memory.put(key, new MemValue(value, ttlSeconds > 0 ? System.currentTimeMillis() + ttlSeconds * 1000 : 0));
    }

    public void delete(String key) {
        memory.remove(key);
        try {
            redis.delete(key);
            onSuccess();
        } catch (Exception e) {
            warnDegrade("delete", e);
            if (strict()) throw new BizException(50300, 503, "缓存服务暂不可用，请稍后重试");
        }
    }

    public void deleteByPattern(String pattern) {
        String regex = pattern.replace(".", "\\.").replace("*", ".*");
        memory.keySet().removeIf(k -> k.matches(regex));
        try {
            var keys = redis.keys(pattern);
            if (keys != null && !keys.isEmpty()) {
                redis.delete(keys);
            }
            onSuccess();
        } catch (Exception e) {
            warnDegrade("deleteByPattern", e);
            if (strict()) throw new BizException(50300, 503, "缓存服务暂不可用，请稍后重试");
        }
    }

    /** 计数（用于登录限流等），返回自增后的值 */
    public long increment(String key, long ttlSeconds) {
        try {
            Long v = redis.opsForValue().increment(key);
            if (v != null && ttlSeconds > 0 && v == 1L) {
                redis.expire(key, Duration.ofSeconds(ttlSeconds));
            }
            onSuccess();
            return v == null ? 0 : v;
        } catch (Exception e) {
            warnDegrade("increment", e);
            if (strict()) throw new BizException(50300, 503, "缓存服务暂不可用，请稍后重试");
            long now = System.currentTimeMillis();
            MemCounter c = counters.compute(key, (k, old) -> {
                MemCounter cur = (old == null || (old.expireAt > 0 && old.expireAt < now)) ? new MemCounter() : old;
                cur.value++;
                if (cur.expireAt == 0 && ttlSeconds > 0) cur.expireAt = now + ttlSeconds * 1000;
                return cur;
            });
            return c.value;
        }
    }

    public long getCounter(String key) {
        try {
            String v = redis.opsForValue().get(key);
            onSuccess();
            return v == null ? 0 : Long.parseLong(v);
        } catch (Exception e) {
            warnDegrade("getCounter", e);
            MemCounter c = counters.get(key);
            if (c == null || (c.expireAt > 0 && c.expireAt < System.currentTimeMillis())) return 0;
            return c.value;
        }
    }

    public void resetCounter(String key) {
        counters.remove(key);
        try {
            redis.delete(key);
            onSuccess();
        } catch (Exception e) {
            warnDegrade("resetCounter", e);
        }
    }

    /** 入队（列表尾部），失败时写入本地内存队列 */
    public void enqueue(String queue, String payload) {
        try {
            redis.opsForList().leftPush(queue, payload);
            onSuccess();
        } catch (Exception e) {
            warnDegrade("enqueue", e);
            queues.computeIfAbsent(queue, k -> new ArrayDeque<>()).addLast(payload);
        }
    }

    public String dequeue(String queue) {
        try {
            String v = redis.opsForList().rightPop(queue);
            onSuccess();
            if (v != null) return v;
        } catch (Exception e) {
            warnDegrade("dequeue", e);
        }
        Deque<String> q = queues.get(queue);
        return q == null ? null : q.pollFirst();
    }

    public List<String> peekQueue(String queue, int max) {
        List<String> out = new ArrayList<>();
        try {
            List<String> items = redis.opsForList().range(queue, 0, max - 1);
            if (items != null) out.addAll(items);
            onSuccess();
            return out;
        } catch (Exception e) {
            warnDegrade("peekQueue", e);
        }
        Deque<String> q = queues.get(queue);
        if (q != null) {
            int i = 0;
            for (String s : q) {
                if (i++ >= max) break;
                out.add(s);
            }
        }
        return out;
    }

    /** 尝试获取分布式锁；Redis 不可用时退化为本地可重入锁 */
    public boolean tryLock(String key, long ttlMillis) {
        try {
            Boolean ok = redis.opsForValue().setIfAbsent(key, "1", Duration.ofMillis(ttlMillis));
            onSuccess();
            return Boolean.TRUE.equals(ok);
        } catch (Exception e) {
            warnDegrade("tryLock", e);
            if (strict()) throw new BizException(50300, 503, "缓存服务暂不可用，请稍后重试");
        }
        ReentrantLock lock = localLocks.computeIfAbsent(key, k -> new ReentrantLock());
        try {
            return lock.tryLock(0, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    public void unlock(String key) {
        try {
            Boolean exists = redis.hasKey(key);
            if (Boolean.TRUE.equals(exists)) {
                redis.delete(key);
            }
            onSuccess();
        } catch (Exception e) {
            warnDegrade("unlock", e);
        }
        ReentrantLock lock = localLocks.get(key);
        if (lock != null && lock.isHeldByCurrentThread()) {
            lock.unlock();
        }
    }

    public <T> T withLock(String key, long ttlMillis, Supplier<T> action) {
        if (!tryLock(key, ttlMillis)) {
            throw BizException.conflict("操作正在处理中，请稍后重试");
        }
        try {
            return action.get();
        } finally {
            unlock(key);
        }
    }

    @PreDestroy
    public void clearMemory() {
        memory.clear();
        counters.clear();
        queues.clear();
    }
}
