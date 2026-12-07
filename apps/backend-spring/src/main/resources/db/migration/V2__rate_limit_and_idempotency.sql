CREATE TABLE rate_limit_counters (
    bucket_key   text        NOT NULL,
    window_start timestamptz NOT NULL,
    count        integer     NOT NULL,
    PRIMARY KEY (bucket_key, window_start)
);

CREATE TABLE idempotency_records (
    subject       text        NOT NULL,
    operation     text        NOT NULL,
    key_hash      text        NOT NULL,
    request_hash  text        NOT NULL,
    state         text        NOT NULL CHECK (state IN ('IN_PROGRESS', 'COMPLETED')),
    response_body jsonb,
    expires_at    timestamptz NOT NULL,
    PRIMARY KEY (subject, operation, key_hash)
);
