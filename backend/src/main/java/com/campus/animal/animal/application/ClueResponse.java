package com.campus.animal.animal.application;

import com.campus.animal.animal.domain.*;
import java.time.Instant;
import java.util.List;

public record ClueResponse(long id, long areaId, Long animalId, String appearance, Instant foundAt,
        List<Long> mediaIds, ClueStatus status, int version, ReviewDecision recommendation,
        Long targetAnimalId, String note) {
    public static ClueResponse from(AnimalClue c) {
        return new ClueResponse(c.id(),c.areaId(),c.animalId(),c.appearance(),c.foundAt(),
                c.mediaIds(),c.status(),c.version(),c.recommendation(),c.targetAnimalId(),c.note());
    }
}
