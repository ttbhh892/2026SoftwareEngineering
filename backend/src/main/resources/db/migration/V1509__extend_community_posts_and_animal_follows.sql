ALTER TABLE community_posts
    ADD COLUMN animal_id BIGINT NULL,
    ADD INDEX idx_community_animal_time(animal_id, visibility, status, created_at, id);
UPDATE community_posts SET animal_id=reference_id WHERE reference_type='ANIMAL';
ALTER TABLE community_post_history
    ADD COLUMN media_ids JSON NULL,
    ADD COLUMN animal_id BIGINT NULL,
    ADD COLUMN reference_type VARCHAR(24) NULL,
    ADD COLUMN reference_id BIGINT NULL;
CREATE TABLE animal_follows (
    user_id BIGINT NOT NULL,
    animal_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (user_id, animal_id),
    INDEX idx_animal_follow_mine(user_id, created_at, animal_id)
);
