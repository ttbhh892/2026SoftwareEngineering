package com.campus.animal.support.api;

public interface MediaVisibilityPort {
    boolean canReadPublic(String targetType, long targetId);
}
