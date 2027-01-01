# Architecture decisions [[01-architecture]]

Date | Decision | Rationale
---|---|---
2027-01-01 | Android only, Kotlin, Compose, Material 3, Media3 | Background playback through MediaSessionService
2027-01-01 | openfy-ffi and UniFFI 0.33.0 | Generate Kotlin bindings from the native library with an optional CLI tool
2027-01-01 | Cargo edition 2024, resolver 3 | Shared mobile and CLI workspace
2027-01-01 | Bundled rusqlite and Tokio | Portable SQLite and isolated blocking work
2027-01-01 | lofty, walkdir, blake3 | Tags, directory traversal, full file hashes and artwork
2027-01-01 | serde, serde_json, unicode-normalization, thiserror | Data transfer, matching and typed errors
2027-01-01 | openfy-core and openfy-cli 0.1.0, edition 2024 | CLI depends on the core crate by relative path

## Versions declared in crates/core/Cargo.toml

- rusqlite 0.44.0 (bundled), tokio 1.55.1 (rt)
- lofty 0.26.0, walkdir 3.1.1, blake3 1.8.9
- serde 1.0.230 (derive), serde_json 1.0.158
- unicode-normalization 0.1.26, thiserror 2.0.30
- csv 1.4.0 for offline exports with quoted fields and embedded commas
