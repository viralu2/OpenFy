CREATE TABLE tracks(
 id INTEGER PRIMARY KEY, path TEXT UNIQUE NOT NULL, data TEXT NOT NULL,
 title TEXT NOT NULL, artist TEXT NOT NULL, ms INTEGER, isrc TEXT,
 hash TEXT NOT NULL, terms TEXT NOT NULL, favorite INTEGER NOT NULL DEFAULT 0 CHECK(favorite IN (0,1))
);
CREATE INDEX codes ON tracks(isrc);
CREATE INDEX metadata ON tracks(title,artist,ms);
CREATE INDEX hashes ON tracks(hash);
CREATE TABLE playlists(name TEXT PRIMARY KEY NOT NULL);
CREATE TABLE entries(name TEXT NOT NULL REFERENCES playlists(name) ON DELETE CASCADE,
 pos INTEGER NOT NULL, track INTEGER NOT NULL REFERENCES tracks(id) ON DELETE CASCADE,
 PRIMARY KEY(name,pos));
PRAGMA user_version=1;
