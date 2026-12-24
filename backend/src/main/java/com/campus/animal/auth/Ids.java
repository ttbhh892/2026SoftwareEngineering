package com.campus.animal.auth;

import java.security.SecureRandom;

final class Ids {
    private static final SecureRandom RANDOM = new SecureRandom();

    // Keep numeric IDs exactly representable in JavaScript.
    static long next() {
        return RANDOM.nextLong(1, 1L << 53);
    }
}
