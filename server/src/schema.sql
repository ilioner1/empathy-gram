PRAGMA foreign_keys=ON;
PRAGMA journal_mode=DELETE;
PRAGMA secure_delete=ON;
PRAGMA auto_vacuum=FULL;
PRAGMA synchronous=FULL;
PRAGMA temp_store=MEMORY;
CREATE TABLE IF NOT EXISTS users(
 name TEXT PRIMARY KEY, pass TEXT NOT NULL, nickname TEXT NOT NULL,
 master INTEGER NOT NULL DEFAULT 0, until_ts INTEGER NOT NULL DEFAULT 0,
 pub TEXT, share TEXT NOT NULL, token TEXT UNIQUE, expires INTEGER NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX IF NOT EXISTS one_master ON users(master) WHERE master=1;
CREATE TABLE IF NOT EXISTS mail(
 id TEXT PRIMARY KEY, sender TEXT NOT NULL REFERENCES users(name),
 dest TEXT NOT NULL REFERENCES users(name), kind TEXT NOT NULL,
 created INTEGER NOT NULL, expires INTEGER NOT NULL, body BLOB, size INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS inbox ON mail(dest,created);
CREATE INDEX IF NOT EXISTS ttl ON mail(expires);
CREATE INDEX IF NOT EXISTS oldest ON mail(kind,created);
