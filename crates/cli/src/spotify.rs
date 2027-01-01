use openfy_core::{Error, Result};
use std::io::Write;
use std::process::{Command, Stdio};

pub fn fetch(route: &str) -> Result<Vec<u8>> {
    let token = std::env::var("SPOTIFY_ACCESS_TOKEN").map_err(|_| {
        Error::Playlist("Set SPOTIFY_ACCESS_TOKEN to a Spotify user access token".into())
    })?;
    if token.is_empty() || token.contains(['\r', '\n', '"', '\\']) {
        return Err(Error::Playlist("Invalid Spotify token".into()));
    }
    // Keep the bearer token out of process arguments and disable user curl defaults.
    let mut child = Command::new("curl")
        .args([
            "-q",
            "--silent",
            "--show-error",
            "--max-time",
            "30",
            "--write-out",
            "%{http_code}",
            "--config",
            "-",
        ])
        .arg(format!("https://api.spotify.com/v1/{route}"))
        .env_remove("SPOTIFY_ACCESS_TOKEN")
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .spawn()?;
    let mut stdin = child
        .stdin
        .take()
        .ok_or_else(|| std::io::Error::other("Missing curl stdin"))?;
    let sent = writeln!(stdin, "header = \"Authorization: Bearer {token}\"");
    drop(stdin);
    let output = child.wait_with_output()?;
    sent?;
    if !output.status.success() || output.stdout.len() < 3 {
        return Err(Error::Playlist("Spotify request failed".into()));
    }
    let mut body = output.stdout;
    let status = body.split_off(body.len() - 3);
    let reason = match status.as_slice() {
        b"200" => return Ok(body),
        b"401" => "Invalid or expired Spotify token",
        b"403" => "Spotify access denied. Check playlist ownership and permissions",
        b"404" => "Spotify resource unavailable",
        b"429" => "Spotify rate limit reached. Try again later",
        _ => "Spotify request failed",
    };
    Err(Error::Playlist(format!(
        "{reason} (HTTP {})",
        String::from_utf8_lossy(&status)
    )))
}
