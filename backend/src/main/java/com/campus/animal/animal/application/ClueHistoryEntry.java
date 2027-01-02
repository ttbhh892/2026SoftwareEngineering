package com.campus.animal.animal.application;

import java.time.Instant;

public record ClueHistoryEntry(int version, String action, String status, String reason, Instant createdAt) {}
