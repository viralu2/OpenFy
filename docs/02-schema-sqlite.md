# SQLite v1

- Migrate user_version from 0 to 1 under BEGIN IMMEDIATE. Reject unknown versions.
- tracks(id PK, path UNIQUE, data JSON, title, artist, ms, isrc, hash, terms, favorite).
- Index isrc, (title, artist, ms) and hash. Search scans normalized terms with instr.
- playlists(name PK) and entries(name FK, pos, track FK) use cascading deletes. The entries primary key is (name, pos).
- Replace playlists in a transaction and allow repeated tracks. Rescans preserve IDs and favorites.
- Flag duplicates by identical full BLAKE3 hashes or matching titles and artists with durations within two seconds. Keep both files.
- [[01-architecture]] prioritizes ISRC, then nonempty titles and artists normalized with NFKD, lowercased and stripped of accents and punctuation.
- Omitted JSON durations disable duration filtering. Ties for the best match return Ambiguous.

- Optional track JSON fields added_at (Unix seconds) and gain_db (ReplayGain track gain) use schema v1. The first upsert assigns the timestamp and subsequent scans preserve it.
- VACUUM INTO exports a consistent snapshot. Restore reads a version-checked source and rebuilds the existing tables in one transaction, preserving track IDs, favorites and playlist positions.
