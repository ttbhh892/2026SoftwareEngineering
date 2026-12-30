package com.campus.animal.animal.infrastructure;

import java.time.Instant;

public record ClueRow(long id, long reporterId, long areaId, Long animalId, String appearance,
        Instant foundAt, String status, int version, Long reviewerId, String recommendation,
        Long targetAnimalId, String note, Instant createdAt, Instant updatedAt, String mediaIds) {}
