CREATE TABLE regions (
    code VARCHAR(20) PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    parent_code VARCHAR(20) REFERENCES regions (code),
    level VARCHAR(20) NOT NULL CHECK (level IN ('SIDO', 'SIGUNGU', 'EUPMYEONDONG')),
    is_active BOOLEAN NOT NULL
);

CREATE TABLE interests (
    id SMALLINT PRIMARY KEY,
    name VARCHAR(30) NOT NULL,
    display_order SMALLINT NOT NULL,
    is_active BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE user_profiles (
    user_id BIGINT PRIMARY KEY REFERENCES users (id),
    nickname VARCHAR(12) NOT NULL CHECK (char_length(btrim(nickname)) BETWEEN 2 AND 12),
    profile_image_key VARCHAR(500) NOT NULL,
    gender VARCHAR(10) NOT NULL CHECK (gender IN ('MALE', 'FEMALE')),
    region_code VARCHAR(20) NOT NULL REFERENCES regions (code),
    bio VARCHAR(150),
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE user_interests (
    user_id BIGINT NOT NULL REFERENCES users (id),
    interest_id SMALLINT NOT NULL REFERENCES interests (id),
    PRIMARY KEY (user_id, interest_id)
);
