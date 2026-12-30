-- Append-only MVP decision evidence; full history API and timeout workflow belong to #32.
CREATE TABLE animal_clue_decisions (
    id BIGINT NOT NULL PRIMARY KEY,
    clue_id BIGINT NOT NULL,
    operator_id BIGINT NOT NULL,
    action VARCHAR(40) NOT NULL,
    from_status VARCHAR(32) NOT NULL,
    to_status VARCHAR(32) NOT NULL,
    target_animal_id BIGINT NULL,
    reason VARCHAR(1000) NULL,
    resulting_version INT NOT NULL,
    request_id VARCHAR(80) NOT NULL,
    created_at DATETIME(3) NOT NULL,
    CONSTRAINT fk_decision_clue FOREIGN KEY (clue_id) REFERENCES animal_clues(id),
    CONSTRAINT fk_decision_operator FOREIGN KEY (operator_id) REFERENCES users(id),
    CONSTRAINT uk_clue_decision_version UNIQUE (clue_id, resulting_version),
    INDEX idx_clue_decision_time (clue_id, created_at, id)
);
