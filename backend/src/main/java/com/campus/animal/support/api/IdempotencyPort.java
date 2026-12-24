package com.campus.animal.support.api;

import java.time.Duration;
import java.util.function.Supplier;

public interface IdempotencyPort {

    <T> T execute(IdempotencyContext context, Supplier<T> action);

    record IdempotencyContext(
            long userId,
            String endpoint,
            String key,
            String requestDigest,
            Duration retention,
            Class<?> responseType,
            int responseStatus) {
        public IdempotencyContext(long userId, String endpoint, String key, String requestDigest,
                Duration retention) {
            this(userId, endpoint, key, requestDigest, retention, Object.class, 200);
        }
    }
}
