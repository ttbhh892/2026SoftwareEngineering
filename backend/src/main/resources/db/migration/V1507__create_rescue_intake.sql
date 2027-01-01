CREATE TABLE rescue_clues (
 id BIGINT PRIMARY KEY, reporter_id BIGINT NOT NULL, area_id BIGINT NOT NULL,
 summary VARCHAR(1000) NOT NULL, private_data TEXT NULL, media_ids JSON NOT NULL,
 status VARCHAR(32) NOT NULL, verifier_id BIGINT NULL, reason VARCHAR(1000) NULL,
 version INT NOT NULL DEFAULT 0, created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL,
 FOREIGN KEY (reporter_id) REFERENCES users(id), FOREIGN KEY (verifier_id) REFERENCES users(id),
 FOREIGN KEY (area_id) REFERENCES activity_areas(id),
 CHECK (version >= 0), CHECK (status IN ('PENDING_VERIFICATION','VERIFIED','ASSESSED','CONVERTED','REJECTED','EXPIRED','DUPLICATE')),
 INDEX idx_rescue_clue_reporter (reporter_id,created_at,id), INDEX idx_rescue_clue_status (status,created_at,id)
);
CREATE TABLE rescue_assessments (
 id BIGINT PRIMARY KEY, clue_id BIGINT NULL, assessor_id BIGINT NOT NULL,
 urgency VARCHAR(16) NOT NULL, facts VARCHAR(1000) NOT NULL, measures VARCHAR(1000) NOT NULL,
 created_at DATETIME(3) NOT NULL,
 UNIQUE (clue_id), FOREIGN KEY (clue_id) REFERENCES rescue_clues(id), FOREIGN KEY (assessor_id) REFERENCES users(id),
 CHECK (urgency IN ('LOW','MEDIUM','HIGH','CRITICAL'))
);
CREATE TABLE rescue_cases (
 id BIGINT PRIMARY KEY, clue_id BIGINT NULL, assessment_id BIGINT NOT NULL, animal_id BIGINT NOT NULL,
 owner_id BIGINT NOT NULL, urgency VARCHAR(16) NOT NULL, summary VARCHAR(1000) NOT NULL,
 status VARCHAR(32) NOT NULL, version INT NOT NULL DEFAULT 0, created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL,
 UNIQUE (clue_id), UNIQUE (assessment_id), FOREIGN KEY (clue_id) REFERENCES rescue_clues(id),
 FOREIGN KEY (assessment_id) REFERENCES rescue_assessments(id), FOREIGN KEY (animal_id) REFERENCES animals(id),
 FOREIGN KEY (owner_id) REFERENCES users(id), CHECK (version >= 0),
 CHECK (urgency IN ('LOW','MEDIUM','HIGH','CRITICAL')),
 CHECK (status IN ('PENDING_ASSESSMENT','PENDING_DISPATCH','IN_PROGRESS','WAITING_EXTERNAL','MEDICAL','RECOVERING','RESOLVED','CANCELLED','REOPENED')),
 INDEX idx_rescue_case_status (status,created_at,id)
);
ALTER TABLE media_bindings DROP CHECK ck_media_binding_target;
ALTER TABLE media_bindings ADD CONSTRAINT ck_media_binding_target CHECK (target_type IN ('ANIMAL_CLUE','RESCUE_CLUE'));
