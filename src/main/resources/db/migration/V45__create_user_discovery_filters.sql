CREATE TABLE user_discover_filters (
    user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    gender_filter VARCHAR(20) NOT NULL CHECK (gender_filter IN ('ALL','MALE','FEMALE','MIXED')),
    min_age SMALLINT,
    max_age SMALLINT,
    age_60_plus BOOLEAN NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CHECK ((min_age IS NULL AND max_age IS NULL AND NOT age_60_plus)
        OR (min_age IS NOT NULL AND min_age BETWEEN 19 AND 60
            AND ((age_60_plus AND max_age IS NULL)
                OR (NOT age_60_plus AND max_age IS NOT NULL AND max_age BETWEEN min_age AND 59))))
);

CREATE TABLE user_filter_regions (
    user_id BIGINT NOT NULL REFERENCES user_discover_filters(user_id) ON DELETE CASCADE,
    region_code VARCHAR(20) NOT NULL REFERENCES regions(code),
    PRIMARY KEY (user_id, region_code)
);

CREATE TABLE user_filter_interests (
    user_id BIGINT NOT NULL REFERENCES user_discover_filters(user_id) ON DELETE CASCADE,
    interest_id SMALLINT NOT NULL REFERENCES interests(id),
    PRIMARY KEY (user_id, interest_id)
);
