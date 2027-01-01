param([ValidateSet('arm64-v8a','x86_64')][string]$Abi = 'arm64-v8a')

$ErrorActionPreference = 'Stop'
function Invoke-Cargo {
    & cargo @args
    if ($LASTEXITCODE -ne 0) { throw "cargo failed ($LASTEXITCODE)" }
}

Push-Location (Split-Path $PSScriptRoot -Parent)
try {
    $out = "android/build/rust-$Abi"
    Invoke-Cargo build -p openfy-ffi --lib
    Invoke-Cargo run -p openfy-ffi --features bindgen --bin uniffi-bindgen -- generate --library target/debug/openfy_ffi.dll --language kotlin --out-dir "$out/kotlin" --no-format
    Invoke-Cargo ndk -t $Abi --platform 26 -o "$out/jniLibs" build -p openfy-ffi --lib --release

    $dest = "android/native"
    New-Item -ItemType Directory -Force "$dest/kotlin/uniffi/openfy_ffi", "$dest/jniLibs/$Abi" | Out-Null
    # UniFFI 0.33 generates a field and a computed Exception.message for the same value.
    $binding = 'kotlin/uniffi/openfy_ffi/openfy_ffi.kt'
    $source = [IO.File]::ReadAllText("$PWD/$out/$binding")
    $duplicate = 'override val message\s+get\(\) = "message=\$\{ `message` \}"'
    $source = $source -replace $duplicate, ''
    $source = $source.Replace('val `message`: kotlin.String', 'override val `message`: kotlin.String')
    [IO.File]::WriteAllText("$PWD/$dest/$binding", $source)
    Copy-Item "$out/jniLibs/$Abi/libopenfy_ffi.so" "$dest/jniLibs/$Abi/"
} finally {
    Pop-Location
}
