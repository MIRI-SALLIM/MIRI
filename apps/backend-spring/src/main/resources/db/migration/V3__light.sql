CREATE TABLE light_sessions (
    id                   uuid        PRIMARY KEY,
    invite_code          char(6)     NOT NULL UNIQUE,
    question_set_version text        NOT NULL,
    status               text        NOT NULL CHECK (status IN ('COLLECTING', 'READY')),
    created_at           timestamptz NOT NULL,
    expires_at           timestamptz NOT NULL,
    creator_key_hash     text        UNIQUE,
    ready_at             timestamptz,
    cached_result        jsonb,
    CHECK ((status = 'READY') = (cached_result IS NOT NULL))
);

CREATE INDEX light_sessions_expires_at_idx ON light_sessions (expires_at);

CREATE TABLE light_participants (
    id             uuid        PRIMARY KEY,
    session_id     uuid        NOT NULL REFERENCES light_sessions ON DELETE CASCADE,
    role           char(1)     NOT NULL CHECK (role IN ('A', 'B')),
    token_hash     text        NOT NULL UNIQUE,
    join_key_hash  text,
    created_at     timestamptz NOT NULL,
    completed_at   timestamptz,
    last_nudged_at timestamptz,
    UNIQUE (session_id, role)
);

CREATE TABLE light_answers (
    participant_id uuid     REFERENCES light_participants ON DELETE CASCADE,
    question_index smallint,
    answer_value   smallint CHECK (answer_value BETWEEN 0 AND 3),
    guess_value    smallint CHECK (guess_value BETWEEN 0 AND 3),
    PRIMARY KEY (participant_id, question_index)
);
