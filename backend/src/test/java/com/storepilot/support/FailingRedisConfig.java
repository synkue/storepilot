package com.storepilot.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.util.Collection;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * 用“始终失败”的 StringRedisTemplate 替换真实 Redis 客户端，模拟 Redis 不可用：
 * - 所有 Redis 调用立即抛出连接异常，无网络等待，测试稳定且不依赖本机 Redis；
 * - 配合 storepilot.redis.fallback=memory 验证降级，配合 strict 验证快速失败与明确错误。
 */
@TestConfiguration
public class FailingRedisConfig {

    @Bean
    @Primary
    public StringRedisTemplate failingStringRedisTemplate() {
        return new FailingStringRedisTemplate();
    }

    static class FailingStringRedisTemplate extends StringRedisTemplate {

        private static RedisConnectionFailureException down() {
            return new RedisConnectionFailureException("模拟 Redis 不可用（自动化测试）");
        }

        @Override
        public void afterPropertiesSet() {
            // 跳过父类初始化，避免触碰连接工厂
        }

        @Override
        public RedisConnectionFactory getConnectionFactory() {
            throw down();
        }

        @Override
        public ValueOperations<String, String> opsForValue() {
            throw down();
        }

        @Override
        public ListOperations<String, String> opsForList() {
            throw down();
        }

        @Override
        public Boolean delete(String key) {
            throw down();
        }

        @Override
        public Long delete(Collection<String> keys) {
            throw down();
        }

        @Override
        public Set<String> keys(String pattern) {
            throw down();
        }

        @Override
        public Boolean hasKey(String key) {
            throw down();
        }

        @Override
        public Boolean expire(String key, long timeout, TimeUnit unit) {
            throw down();
        }
    }
}
