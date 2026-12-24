package com.campus.animal.support.infrastructure;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.campus.animal.support.api.*;
import com.campus.animal.support.web.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionSupport implements AuditPort, OutboxPort, IdempotencyPort {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    TransactionSupport(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditRecord log) {
        db.update("""
                INSERT INTO audit_logs(id,operator_id,action,target_type,target_id,result,reason,request_id)
                VALUES(?,?,?,?,?,?,?,?)
                """, IdWorker.getId(), log.operatorId(), log.action(), log.targetType(), log.targetId(),
                log.result(), log.reason(), log.requestId());
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(DomainEvent event) {
        db.update("""
                INSERT INTO notification_outbox(id,event_id,event_type,event_version,recipient_id,
                    trace_id,payload,status,available_at)
                VALUES(?,?,?,?,?,?,?,'PENDING',?)
                """, IdWorker.getId(), event.eventId(), event.eventType(), event.eventVersion(),
                event.recipientId(), event.traceId(), encode(event.payload()), Timestamp.from(event.occurredAt()));
    }

    @Override
    @Transactional
    public <T> T execute(IdempotencyContext ctx, Supplier<T> action) {
        if (ctx.retention().isNegative() || ctx.retention().isZero() || ctx.key().isBlank()) {
            throw new IllegalArgumentException("Invalid retention or key");
        }
        // MySQL locks the unique key until the caller's transaction commits or rolls back.
        db.update("""
                INSERT INTO idempotency_records(id,user_id,endpoint,idempotency_key,request_digest,expires_at)
                VALUES(?,?,?,?,?,?) ON DUPLICATE KEY UPDATE id=id
                """, IdWorker.getId(), ctx.userId(), ctx.endpoint(), ctx.key(), ctx.requestDigest(), expiry(ctx));
        var row = db.queryForObject("""
                SELECT id,request_digest,response_body,expires_at FROM idempotency_records
                WHERE user_id=? AND endpoint=? AND idempotency_key=? FOR UPDATE
                """, (rs, i) -> new Entry(rs.getLong(1), rs.getString(2), rs.getString(3),
                        rs.getTimestamp(4).toInstant()), ctx.userId(), ctx.endpoint(), ctx.key());
        if (row.body != null && row.expires.isAfter(Instant.now())) {
            if (!row.digest.equals(ctx.requestDigest())) {
                throw new BusinessException("DUPLICATE_REQUEST", "相同幂等键的请求内容不同", HttpStatus.CONFLICT);
            }
            return decode(row.body, ctx.responseType());
        }
        T result = action.get();
        db.update("""
                UPDATE idempotency_records SET request_digest=?,response_status=?,response_body=?,expires_at=?
                WHERE id=?
                """, ctx.requestDigest(), ctx.responseStatus(), encode(result), expiry(ctx), row.id);
        return result;
    }

    private record Entry(long id, String digest, String body, Instant expires) {}

    private Timestamp expiry(IdempotencyContext ctx) {
        return Timestamp.from(Instant.now().plus(ctx.retention()));
    }

    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Invalid JSON result", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T decode(String body, Class<?> type) {
        try {
            return (T) json.readValue(body, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Invalid stored response", ex);
        }
    }
}
