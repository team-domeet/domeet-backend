ALTER TABLE users ADD CONSTRAINT users_verified_identity_key_unique UNIQUE (verified_identity_key);
