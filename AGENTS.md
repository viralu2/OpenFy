# OpenFy

OpenFy is a mobile player for local audio. Rust indexes files and matches playlists.

Read `docs/00-INDEX.md` before editing, then only the micro-notes needed for the task. Avoid bulk reads of the repository or documentation. When changing architecture, schema, APIs or decisions, update only the relevant note and mark progress in `docs/05-roadmap.md`.

Write code, comments, documentation and commit messages in English. Keep public changes free of personal names, machine-specific paths and private file examples. Use repository-relative commands and generic test data. Review generated artifacts for private information before publishing.

- Run `cargo check`, `cargo test` and `cargo clippy --all-targets`.
- Use `cargo add` for Rust dependencies and `thiserror` for errors.
- Avoid `.unwrap()` and `.expect()`.
