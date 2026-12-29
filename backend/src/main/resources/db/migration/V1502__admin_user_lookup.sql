CREATE INDEX idx_users_created_id ON users(created_at, id);
CREATE INDEX idx_users_status_created_id ON users(status, created_at, id);
