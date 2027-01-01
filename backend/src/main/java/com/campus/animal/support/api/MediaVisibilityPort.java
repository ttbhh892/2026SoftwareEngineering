package com.campus.animal.support.api;

public interface MediaVisibilityPort {
    default boolean canReadAuthenticated(CurrentUser actor, String targetType, long targetId) { return false; }
    boolean canReadPublic(String targetType, long targetId);
}
