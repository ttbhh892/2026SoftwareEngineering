CREATE TABLE activity_areas (
    id BIGINT NOT NULL PRIMARY KEY,
    public_name VARCHAR(100) NOT NULL,
    geofence_ciphertext TEXT NULL,
    privacy_level INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT ck_area_privacy CHECK (privacy_level >= 0),
    INDEX idx_area_privacy (privacy_level)
);

CREATE TABLE animals (
    id BIGINT NOT NULL PRIMARY KEY,
    area_id BIGINT NOT NULL,
    display_name VARCHAR(100) NULL,
    species VARCHAR(16) NOT NULL,
    appearance VARCHAR(1000) NOT NULL,
    status VARCHAR(32) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT fk_animal_area FOREIGN KEY (area_id) REFERENCES activity_areas(id),
    CONSTRAINT ck_animal_species CHECK (species IN ('CAT','DOG','OTHER')),
    CONSTRAINT ck_animal_status CHECK (status IN ('NORMAL','RESCUING','RECOVERING','ADOPTABLE','TRIAL','ADOPTED','MISSING','DECEASED','ARCHIVED')),
    CONSTRAINT ck_animal_version CHECK (version >= 0),
    INDEX idx_animal_status_created (status, created_at, id),
    INDEX idx_animal_created (created_at, id),
    INDEX idx_animal_area_status (area_id, status)
);

CREATE TABLE animal_clues (
    id BIGINT NOT NULL PRIMARY KEY,
    reporter_id BIGINT NOT NULL,
    area_id BIGINT NOT NULL,
    animal_id BIGINT NULL,
    appearance VARCHAR(1000) NOT NULL,
    found_at DATETIME(3) NOT NULL,
    status VARCHAR(32) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    reviewer_id BIGINT NULL,
    recommendation VARCHAR(40) NULL,
    target_animal_id BIGINT NULL,
    note VARCHAR(1000) NULL,
    media_ids JSON NOT NULL,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    CONSTRAINT fk_clue_reporter FOREIGN KEY (reporter_id) REFERENCES users(id),
    CONSTRAINT fk_clue_reviewer FOREIGN KEY (reviewer_id) REFERENCES users(id),
    CONSTRAINT fk_clue_area FOREIGN KEY (area_id) REFERENCES activity_areas(id),
    CONSTRAINT fk_clue_animal FOREIGN KEY (animal_id) REFERENCES animals(id),
    CONSTRAINT fk_clue_target FOREIGN KEY (target_animal_id) REFERENCES animals(id),
    CONSTRAINT ck_clue_version CHECK (version >= 0),
    CONSTRAINT ck_clue_status CHECK (status IN ('PENDING_VERIFICATION','VERIFYING','PENDING_SUPPLEMENT','PENDING_APPROVAL','LINKED','CREATED_ANIMAL','REJECTED','EXPIRED')),
    CONSTRAINT ck_clue_final_link CHECK ((status IN ('LINKED','CREATED_ANIMAL') AND animal_id IS NOT NULL) OR (status NOT IN ('LINKED','CREATED_ANIMAL') AND animal_id IS NULL)),
    INDEX idx_clue_status_created (status, created_at, id),
    INDEX idx_clue_area_found (area_id, found_at),
    INDEX idx_clue_reporter_created (reporter_id, created_at, id)
);
