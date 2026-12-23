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
            Duration retention) {
    }
}
