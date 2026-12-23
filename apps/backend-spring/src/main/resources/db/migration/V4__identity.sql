CREATE TABLE users (
    id                uuid        PRIMARY KEY,
    provider          text        NOT NULL CHECK (provider IN ('kakao')),
    provider_user_id  text        NOT NULL,
    display_name      text,
    profile_image_url text,
    created_at        timestamptz NOT NULL,
    UNIQUE (provider, provider_user_id)
);

CREATE TABLE auth_sessions (
    token_hash text        PRIMARY KEY,
    user_id    uuid        NOT NULL REFERENCES users ON DELETE CASCADE,
    issued_at  timestamptz NOT NULL,
    expires_at timestamptz NOT NULL
);

CREATE INDEX auth_sessions_user_id_idx ON auth_sessions (user_id);
CREATE INDEX auth_sessions_expires_at_idx ON auth_sessions (expires_at);

CREATE TABLE oauth_challenges (
    state_hash    text        PRIMARY KEY,
    browser_hash  text        NOT NULL,
    code_verifier text        NOT NULL,
    return_to     text        NOT NULL,
    expires_at    timestamptz NOT NULL
);

CREATE INDEX oauth_challenges_expires_at_idx ON oauth_challenges (expires_at);
