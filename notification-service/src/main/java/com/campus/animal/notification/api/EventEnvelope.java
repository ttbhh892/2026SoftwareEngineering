package com.campus.animal.notification.api;

import java.time.Instant;
import java.util.Map;

public record EventEnvelope(
        String eventId,
        String eventType,
        int eventVersion,
        Instant occurredAt,
        String traceId,
        long recipientId,
        Map<String, Object> payload) {

    public EventEnvelope {
        payload = Map.copyOf(payload);
    }
}
