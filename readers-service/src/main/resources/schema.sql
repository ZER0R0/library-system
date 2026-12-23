CREATE TABLE IF NOT EXISTS readers (
    id        SERIAL PRIMARY KEY,
    full_name TEXT NOT NULL,
    phone     TEXT NOT NULL
);
