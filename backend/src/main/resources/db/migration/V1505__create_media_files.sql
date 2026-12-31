CREATE TABLE media_files (
    id BIGINT NOT NULL PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    purpose VARCHAR(32) NOT NULL,
    object_key VARCHAR(160) NOT NULL,
    mime_type VARCHAR(32) NOT NULL,
    size_bytes BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_media_object_key UNIQUE (object_key),
    INDEX idx_media_owner_created (owner_id, created_at),
    INDEX idx_media_status_created (status, created_at)
);
