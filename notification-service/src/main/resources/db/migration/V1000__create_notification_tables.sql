CREATE TABLE notifications (
    id BIGINT NOT NULL PRIMARY KEY,
    recipient_id BIGINT NOT NULL,
    event_id VARCHAR(80) NOT NULL,
    type VARCHAR(80) NOT NULL,
    content VARCHAR(2000) NOT NULL,
    status VARCHAR(32) NOT NULL,
    read_at DATETIME(3) NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_notification_event_recipient UNIQUE (event_id, recipient_id),
    INDEX idx_notification_recipient_status (recipient_id, status, created_at)
);

CREATE TABLE consumed_events (
    id BIGINT NOT NULL PRIMARY KEY,
    event_id VARCHAR(80) NOT NULL,
    event_type VARCHAR(120) NOT NULL,
    consumed_at DATETIME(3) NOT NULL,
    CONSTRAINT uk_consumed_event_id UNIQUE (event_id)
);

CREATE TABLE dead_letter_events (
    id BIGINT NOT NULL PRIMARY KEY,
    event_id VARCHAR(80) NOT NULL,
    event_type VARCHAR(120) NOT NULL,
    payload JSON NOT NULL,
    failure_reason VARCHAR(1000) NOT NULL,
    retry_count INT NOT NULL,
    status VARCHAR(32) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_dead_letter_event_id UNIQUE (event_id),
    INDEX idx_dead_letter_status (status, created_at)
);
