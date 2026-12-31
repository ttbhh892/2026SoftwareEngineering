package com.campus.animal.animal.domain;

import java.util.Set;

public enum AnimalStatus {
    NORMAL, RESCUING, RECOVERING, ADOPTABLE, TRIAL, ADOPTED, MISSING, DECEASED, ARCHIVED;

    public boolean isPublic() { return this != ARCHIVED && this != DECEASED; }

    public boolean canTransitionTo(AnimalStatus next) {
        return switch (this) {
            case NORMAL -> Set.of(RESCUING, ADOPTABLE, MISSING, DECEASED).contains(next);
            case RESCUING -> Set.of(RECOVERING, MISSING, DECEASED).contains(next);
            case RECOVERING -> Set.of(NORMAL, ADOPTABLE).contains(next);
            case ADOPTABLE -> Set.of(TRIAL, MISSING).contains(next);
            case TRIAL -> Set.of(ADOPTED, ADOPTABLE).contains(next);
            case ADOPTED -> Set.of(ADOPTABLE, ARCHIVED).contains(next);
            case MISSING -> Set.of(NORMAL, RESCUING, ARCHIVED).contains(next);
            case DECEASED -> next == ARCHIVED;
            case ARCHIVED -> Set.of(NORMAL, ADOPTED).contains(next);
        };
    }
}
