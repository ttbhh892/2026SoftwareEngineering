package com.campus.animal.support.api;

public interface AuditPort {

    void record(AuditRecord record);

    record AuditRecord(
            long operatorId,
            String action,
            String targetType,
            long targetId,
            String result,
            String reason,
            String requestId) {
    }
}
