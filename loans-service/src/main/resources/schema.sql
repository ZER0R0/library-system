CREATE TABLE IF NOT EXISTS loans (
    id         SERIAL PRIMARY KEY,
    reader_id  INTEGER NOT NULL,
    book_title TEXT NOT NULL,
    author     TEXT NOT NULL,
    days       INTEGER NOT NULL DEFAULT 0,
    returned   BOOLEAN NOT NULL DEFAULT FALSE
);
