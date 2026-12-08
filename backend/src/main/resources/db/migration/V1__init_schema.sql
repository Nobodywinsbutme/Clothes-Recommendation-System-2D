-- same tables hibernate used to generate from User and OutfitHistory, now owned by flyway

CREATE TABLE users (
    id                 BIGINT       NOT NULL AUTO_INCREMENT,
    email              VARCHAR(255) NOT NULL,
    password_hash      VARCHAR(255) NOT NULL,
    display_name       VARCHAR(255) NOT NULL,
    style_profile_json TEXT         NULL,
    created_at         DATETIME(6)  NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

CREATE TABLE outfit_history (
    id         BIGINT       NOT NULL AUTO_INCREMENT,
    user_id    BIGINT       NOT NULL,
    title      VARCHAR(255) NULL,
    item_ids   TEXT         NULL,
    created_at DATETIME(6)  NOT NULL,
    CONSTRAINT pk_outfit_history PRIMARY KEY (id),
    CONSTRAINT fk_outfit_history_user FOREIGN KEY (user_id) REFERENCES users (id),
    -- history is always read per user, newest first
    INDEX idx_outfit_history_user_created (user_id, created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;
