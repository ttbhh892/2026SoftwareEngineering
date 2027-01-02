CREATE TABLE rescue_resource_requests (
    id BIGINT PRIMARY KEY,
    case_id BIGINT NOT NULL,
    applicant_id BIGINT NOT NULL,
    category VARCHAR(16) NOT NULL,
    purpose VARCHAR(1000) NOT NULL,
    requested_quantity INT NOT NULL,
    approved_quantity INT NOT NULL DEFAULT 0,
    used_quantity INT NOT NULL DEFAULT 0,
    returned_quantity INT NOT NULL DEFAULT 0,
    consumed_quantity INT NOT NULL DEFAULT 0,
    status VARCHAR(16) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    FOREIGN KEY (case_id) REFERENCES rescue_cases(id),
    FOREIGN KEY (applicant_id) REFERENCES users(id),
    CHECK (category IN ('VEHICLE','CAGE','MEDICINE','EXPENSE','OTHER')),
    CHECK (status IN ('PENDING_REVIEW','APPROVED','REJECTED','CLOSED')),
    CHECK (requested_quantity > 0 AND approved_quantity BETWEEN 0 AND requested_quantity
        AND used_quantity BETWEEN 0 AND approved_quantity AND returned_quantity >= 0
        AND consumed_quantity >= 0 AND returned_quantity <= used_quantity - consumed_quantity AND version >= 0),
    INDEX idx_rescue_resources_case (case_id, created_at, id),
    INDEX idx_rescue_resources_applicant (case_id, applicant_id, created_at, id)
);

CREATE TABLE rescue_resource_history (
    resource_id BIGINT NOT NULL,
    version INT NOT NULL,
    actor_id BIGINT NOT NULL,
    action VARCHAR(16) NOT NULL,
    quantity INT NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (resource_id, version),
    FOREIGN KEY (resource_id) REFERENCES rescue_resource_requests(id),
    FOREIGN KEY (actor_id) REFERENCES users(id),
    CHECK (quantity >= 0)
);
