CREATE TABLE auth_sessions (
    session_id VARCHAR(36) PRIMARY KEY,
    user_id BIGINT NOT NULL,
    refresh_hash CHAR(64) NOT NULL UNIQUE,
    expires_at DATETIME(3) NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(id),
    INDEX idx_sessions_expiry (expires_at)
);

CREATE TABLE volunteer_capabilities (
    user_id BIGINT NOT NULL,
    capability VARCHAR(40) NOT NULL,
    PRIMARY KEY (user_id, capability),
    FOREIGN KEY (user_id) REFERENCES users(id)
);
