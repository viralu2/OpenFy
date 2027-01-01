$ErrorActionPreference = 'Stop'
foreach ($line in @(
    'core lofty walkdir blake3 unicode-normalization thiserror serde_json',
    'core serde --features derive',
    'core rusqlite --features bundled',
    'core tokio --features rt',
    'cli serde_json', 'cli tokio --features macros,rt-multi-thread'
)) {
    $package, $deps = $line.Split(' ')
    cargo add -p "openfy-$package" @deps
    if ($LASTEXITCODE) { exit $LASTEXITCODE }
}
cargo fmt
cargo check
cargo clippy --all-targets
cargo test
