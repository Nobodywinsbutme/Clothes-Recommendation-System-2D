-- Earlier Studio installations may already contain these tables and user data.
CREATE TABLE IF NOT EXISTS studio_looks (
    id CHAR(36) PRIMARY KEY,
    owner_id BIGINT NOT NULL,
    title VARCHAR(80) NOT NULL,
    items JSON NOT NULL,
    answers JSON NOT NULL,
    feedback JSON NOT NULL,
    pair_key VARCHAR(90) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    saved_at TIMESTAMP(6) NULL,
    shared_at TIMESTAMP(6) NULL,
    INDEX (owner_id, saved_at), INDEX (shared_at), INDEX (pair_key),
    FOREIGN KEY (owner_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS studio_loves (
    user_id BIGINT NOT NULL,
    look_key VARCHAR(40) NOT NULL,
    PRIMARY KEY (user_id, look_key),
    INDEX (look_key),
    FOREIGN KEY (user_id) REFERENCES users(id)
);
CREATE TABLE IF NOT EXISTS studio_replacements (
    child_id CHAR(36) PRIMARY KEY,
    parent_id CHAR(36) NOT NULL,
    lasting BOOLEAN NOT NULL,
    FOREIGN KEY (child_id) REFERENCES studio_looks(id),
    FOREIGN KEY (parent_id) REFERENCES studio_looks(id)
);
CREATE TABLE IF NOT EXISTS studio_impressions (
    user_id BIGINT NOT NULL,
    look_id CHAR(36) NOT NULL,
    PRIMARY KEY (user_id, look_id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (look_id) REFERENCES studio_looks(id)
);
