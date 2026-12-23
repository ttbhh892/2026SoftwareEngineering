package com.campus.animal.notification.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class EventEnvelopeTests {

    @Test
    void copiesPayloadToPreventExternalMutation() {
        var mutablePayload = new HashMap<String, Object>();
        mutablePayload.put("animalId", 1001L);

        var envelope = new EventEnvelope(
                "event-1", "animal.clue-approved.v1", 1, Instant.EPOCH,
                "trace-1", 10L, mutablePayload);
        mutablePayload.put("animalId", 2002L);

        assertThat(envelope.payload()).isEqualTo(Map.of("animalId", 1001L));
    }
}
