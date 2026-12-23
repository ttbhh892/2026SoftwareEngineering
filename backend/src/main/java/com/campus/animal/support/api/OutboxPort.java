package com.campus.animal.support.api;

import java.time.Instant;
import java.util.Map;

public interface OutboxPort {

    void append(DomainEvent event);

    record DomainEvent(
            String eventId,
            String eventType,
            int eventVersion,
            Instant occurredAt,
            String traceId,
            long recipientId,
            Map<String, Object> payload) {

        public DomainEvent {
            payload = Map.copyOf(payload);
        }
    }
}
