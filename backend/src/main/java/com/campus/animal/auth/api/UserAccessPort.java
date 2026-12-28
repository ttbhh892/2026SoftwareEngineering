package com.campus.animal.auth.api;

import java.util.Set;

public interface UserAccessPort {
    record UserAccess(boolean active, Set<String> roles, Set<String> capabilities) {}

    UserAccess getAccess(long userId);

    default boolean hasCapability(long userId, String code) {
        return getAccess(userId).capabilities().contains(code);
    }
}
