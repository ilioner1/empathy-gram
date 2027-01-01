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
-- Additive migration for existing 0.4 installations. Never change routing IDs.
CREATE TABLE IF NOT EXISTS handles(
 account TEXT PRIMARY KEY REFERENCES users(name) ON DELETE CASCADE,
 handle TEXT NOT NULL UNIQUE COLLATE NOCASE
);
CREATE TABLE IF NOT EXISTS mail(
 id TEXT PRIMARY KEY, sender TEXT NOT NULL REFERENCES users(name),
 dest TEXT NOT NULL REFERENCES users(name), kind TEXT NOT NULL,
 created INTEGER NOT NULL, expires INTEGER NOT NULL, body BLOB, size INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS inbox ON mail(dest,created);
CREATE INDEX IF NOT EXISTS ttl ON mail(expires);
CREATE INDEX IF NOT EXISTS oldest ON mail(kind,created);

CREATE TABLE IF NOT EXISTS devices(
 id TEXT PRIMARY KEY, account TEXT NOT NULL REFERENCES users(name),
 label TEXT NOT NULL, primary_device INTEGER NOT NULL,
 session TEXT UNIQUE, expiry INTEGER NOT NULL, wake TEXT UNIQUE, last_login INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS by_account ON devices(account);
CREATE TABLE IF NOT EXISTS links(
 account TEXT PRIMARY KEY REFERENCES users(name), ticket TEXT UNIQUE, proof TEXT, bundle TEXT, expiry INTEGER
);
CREATE TABLE IF NOT EXISTS delivery(
 envelope TEXT REFERENCES mail(id) ON DELETE CASCADE,
 device TEXT REFERENCES devices(id) ON DELETE CASCADE,
 PRIMARY KEY(device,envelope)
);
CREATE INDEX IF NOT EXISTS by_envelope ON delivery(envelope);
-- Each installation owns an independent public key. No private identity bundles.
CREATE TABLE IF NOT EXISTS device_keys(
 device TEXT PRIMARY KEY REFERENCES devices(id) ON DELETE CASCADE,
 pub TEXT UNIQUE
);
CREATE TABLE IF NOT EXISTS wrapped_keys(
 envelope TEXT REFERENCES mail(id) ON DELETE CASCADE,
 device TEXT REFERENCES devices(id) ON DELETE CASCADE,
 source TEXT NOT NULL, wrapped TEXT NOT NULL,
 PRIMARY KEY(envelope,device)
);
CREATE TABLE IF NOT EXISTS groups_live(
 id TEXT PRIMARY KEY, owner TEXT REFERENCES users(name), revision INTEGER NOT NULL, spec TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS roster(
 room TEXT REFERENCES groups_live(id) ON DELETE CASCADE, member TEXT REFERENCES users(name),
 PRIMARY KEY(room,member)
);
CREATE INDEX IF NOT EXISTS my_rooms ON roster(member);
