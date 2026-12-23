CREATE TABLE users (
    id BIGINT NOT NULL PRIMARY KEY,
    username VARCHAR(40) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    nickname VARCHAR(40) NOT NULL,
    contact_ciphertext TEXT NULL,
    status VARCHAR(32) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT uk_users_username UNIQUE (username),
    INDEX idx_users_status (status)
);

CREATE TABLE roles (
    id BIGINT NOT NULL PRIMARY KEY,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(80) NOT NULL,
    CONSTRAINT uk_roles_code UNIQUE (code)
);

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role_id BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (user_id, role_id),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_user_roles_role FOREIGN KEY (role_id) REFERENCES roles (id),
    INDEX idx_user_roles_role (role_id)
);

CREATE TABLE volunteer_applications (
    id BIGINT NOT NULL PRIMARY KEY,
    applicant_id BIGINT NOT NULL,
    capabilities JSON NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(32) NOT NULL,
    reviewer_id BIGINT NULL,
    review_reason VARCHAR(1000) NULL,
    version INT NOT NULL DEFAULT 0,
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_volunteer_applicant FOREIGN KEY (applicant_id) REFERENCES users (id),
    CONSTRAINT fk_volunteer_reviewer FOREIGN KEY (reviewer_id) REFERENCES users (id),
    INDEX idx_volunteer_status_created (status, created_at)
);

INSERT INTO roles (id, code, name) VALUES
    (1, 'USER', '注册用户'),
    (2, 'VOLUNTEER', '志愿者'),
    (3, 'MODERATOR', '社区审核员'),
    (4, 'ADMIN', '管理员');
