CREATE TABLE community_posts (
    id BIGINT NOT NULL PRIMARY KEY,
    author_id BIGINT NOT NULL,
    post_type VARCHAR(24) NOT NULL,
    content VARCHAR(5000) NOT NULL,
    topics JSON NOT NULL,
    media_ids JSON NOT NULL,
    reference_type VARCHAR(24) NULL,
    reference_id BIGINT NULL,
    visibility VARCHAR(24) NOT NULL,
    status VARCHAR(24) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    INDEX idx_community_public (visibility, status, created_at, id),
    INDEX idx_community_author (author_id, created_at, id),
    INDEX idx_community_reference (reference_type, reference_id),
    CONSTRAINT ck_community_version CHECK (version >= 0),
    CONSTRAINT ck_community_reference CHECK ((reference_type IS NULL AND reference_id IS NULL) OR (reference_type IS NOT NULL AND reference_id > 0))
);

CREATE TABLE community_post_history (
    id BIGINT NOT NULL PRIMARY KEY,
    post_id BIGINT NOT NULL,
    actor_id BIGINT NOT NULL,
    action VARCHAR(24) NOT NULL,
    content VARCHAR(5000) NOT NULL,
    topics JSON NOT NULL,
    status VARCHAR(24) NOT NULL,
    resulting_version INT NOT NULL,
    request_id VARCHAR(80) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    CONSTRAINT uk_community_history_version UNIQUE(post_id, resulting_version),
    CONSTRAINT fk_community_history_post FOREIGN KEY(post_id) REFERENCES community_posts(id)
);
