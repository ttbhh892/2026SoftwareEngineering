CREATE TABLE rescue_tasks (
    id BIGINT PRIMARY KEY,
    case_id BIGINT NOT NULL,
    task_type VARCHAR(32) NOT NULL,
    required_capability VARCHAR(32) NOT NULL,
    goal VARCHAR(1000) NULL,
    private_scope VARCHAR(32) NOT NULL DEFAULT 'MANAGERS_ONLY',
    deadline DATETIME(3) NOT NULL,
    leader_id BIGINT NULL,
    status VARCHAR(32) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL,
    updated_at DATETIME(3) NOT NULL,
    FOREIGN KEY (case_id) REFERENCES rescue_cases(id),
    FOREIGN KEY (leader_id) REFERENCES users(id),
    CHECK (task_type IN ('FIELD_CHECK','TRANSPORT','MEDICAL','SUPPLY','FOSTER','FOLLOW_UP')),
    CHECK (required_capability IN ('FEEDING','TRANSPORT','MEDICAL_ASSIST','FOSTER','FOLLOW_UP')),
    CHECK (status IN ('WAITING','CLAIMED','IN_PROGRESS','PAUSED','PENDING_REVIEW','COMPLETED','CANCELLED')),
    CHECK (version >= 0),
    CHECK (private_scope IN ('MANAGERS_ONLY','ACTIVE_PARTICIPANTS')),
    INDEX idx_rescue_tasks_case (case_id,created_at,id)
);

CREATE TABLE task_participants (
    id BIGINT PRIMARY KEY,
    task_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    joined_at DATETIME(3) NOT NULL,
    left_at DATETIME(3) NULL,
    leave_reason VARCHAR(1000) NULL,
    active_user_id BIGINT GENERATED ALWAYS AS (CASE WHEN left_at IS NULL THEN user_id ELSE NULL END) STORED,
    FOREIGN KEY (task_id) REFERENCES rescue_tasks(id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    UNIQUE KEY uk_task_active_participant (task_id,active_user_id),
    INDEX idx_task_participant_history (task_id,joined_at,id),
    CHECK ((left_at IS NULL AND leave_reason IS NULL) OR (left_at IS NOT NULL AND leave_reason IS NOT NULL))
);

CREATE TABLE rescue_task_history (
    task_id BIGINT NOT NULL,
    resulting_version INT NOT NULL,
    operator_id BIGINT NOT NULL,
    action VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    leader_id BIGINT NULL,
    reason VARCHAR(1000) NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (task_id,resulting_version),
    FOREIGN KEY (task_id) REFERENCES rescue_tasks(id),
    FOREIGN KEY (operator_id) REFERENCES users(id),
    FOREIGN KEY (leader_id) REFERENCES users(id)
);
