CREATE TABLE audit_logs (
    id BIGINT NOT NULL PRIMARY KEY,
    operator_id BIGINT NOT NULL,
    action VARCHAR(100) NOT NULL,
    target_type VARCHAR(80) NOT NULL,
    target_id BIGINT NOT NULL,
    result VARCHAR(32) NOT NULL,
    reason VARCHAR(1000) NULL,
    request_id VARCHAR(80) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_audit_target (target_type, target_id, created_at),
    INDEX idx_audit_operator (operator_id, created_at)
);

CREATE TABLE idempotency_records (
    id BIGINT NOT NULL PRIMARY KEY,
    user_id BIGINT NOT NULL,
    endpoint VARCHAR(200) NOT NULL,
    idempotency_key VARCHAR(80) NOT NULL,
    request_digest VARCHAR(128) NOT NULL,
    response_status INT NULL,
    response_body JSON NULL,
    expires_at DATETIME(3) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_idempotency UNIQUE (user_id, endpoint, idempotency_key),
    INDEX idx_idempotency_expires (expires_at)
);

CREATE TABLE notification_outbox (
    id BIGINT NOT NULL PRIMARY KEY,
    event_id VARCHAR(80) NOT NULL,
    event_type VARCHAR(120) NOT NULL,
    event_version INT NOT NULL,
    recipient_id BIGINT NOT NULL,
    trace_id VARCHAR(80) NOT NULL,
    payload JSON NOT NULL,
    status VARCHAR(32) NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    available_at DATETIME(3) NOT NULL,
    next_retry_at DATETIME(3) NULL,
    published_at DATETIME(3) NULL,
    last_error VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_outbox_event_id UNIQUE (event_id),
    INDEX idx_outbox_status_retry (status, next_retry_at)
);
