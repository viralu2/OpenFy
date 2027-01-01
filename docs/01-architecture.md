# OpenFy

- crates/core/src/lib.rs defines the models, synchronous Library, normalization and matching.
- crates/core/src/schema.sql creates the [[02-schema-sqlite]] database.
- crates/core/src/scan.rs walks directories with WalkDir, reads tags with Lofty, caches artwork with BLAKE3 and upserts tracks by canonical path. M4A support depends on Lofty. The codec field stores the file format.
- crates/cli runs disk and SQLite operations with Tokio spawn_blocking. It stores openfy.db and covers/ in the working directory.
- crates/ffi exposes MusicLibrary, owned records and typed errors through UniFFI for [[06-android-architecture]]. A shared instance serializes SQLite operations, including scans, with a mutex.
- Plan a FileSource trait for authorized files independently of [[03-api-spotify]].

## CLI

Run ./bootstrap.ps1 in PowerShell from the repository root for initial setup.

~~~powershell
cargo run -p openfy-cli -- scan ./music
cargo run -p openfy-cli -- search summer
cargo run -p openfy-cli -- match examples/playlist_sample.json
~~~
