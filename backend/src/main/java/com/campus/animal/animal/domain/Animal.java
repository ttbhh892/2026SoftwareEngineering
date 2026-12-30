package com.campus.animal.animal.domain;

import java.time.Instant;
import java.util.Objects;

public record Animal(long id, long areaId, String displayName, Species species, String appearance,
        AnimalStatus status, int version, Instant createdAt, Instant updatedAt) {
    public Animal {
        Objects.requireNonNull(species);
        Objects.requireNonNull(status);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(updatedAt);
        if (id <= 0 || areaId <= 0 || version < 0 || appearance == null || appearance.isBlank())
            throw new IllegalArgumentException("Invalid animal");
    }
    public Animal transitionTo(AnimalStatus next, Instant now) {
        if (next == null || !status.canTransitionTo(next))
            throw new DomainViolation("STATE_CONFLICT", "不允许的动物状态变更");
        return new Animal(id, areaId, displayName, species, appearance, next, version + 1, createdAt, now);
    }
}
