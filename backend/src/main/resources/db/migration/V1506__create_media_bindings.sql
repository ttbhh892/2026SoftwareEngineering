CREATE TABLE media_bindings (
    media_id BIGINT NOT NULL PRIMARY KEY,
    target_type VARCHAR(32) NOT NULL,
    target_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_media_binding_file FOREIGN KEY (media_id) REFERENCES media_files(id),
    CONSTRAINT ck_media_binding_target CHECK (target_type IN ('ANIMAL_CLUE')),
    INDEX idx_media_binding_target (target_type, target_id)
);
