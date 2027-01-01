# Planned Spotify import [[05-roadmap]]

Android Library > Playlists > Missing tracks compares an offline CSV or JSON
export or a playlist link with a manually supplied user token. The token stays
in dialog memory. The app fetches playlist items in pages of 50 and skips
unavailable entries and episodes. The read-only UniFFI preview lists only
Missing results, excluding ambiguous matches. Temporary input is deleted after use.

Run `cargo run -p openfy-cli -- download-missing "<link>" catalog.txt downloads`
with the same Spotify credentials below and a trusted local catalog of CC0 MP3s.
Each line declares a license, unique ISRC and direct URL, for example
`CC0-1.0 ABXYZ2700001 https://example.org/sample.mp3` (placeholder).
Only missing songs with a matching Spotify ISRC qualify. Simplified album
entries may lack this field. The CLI trusts the catalog license declaration,
requires hard link support in the destination and checks the embedded ISRC
before indexing. Existing files are never replaced.

For online matching set SPOTIFY_ACCESS_TOKEN to a current Spotify user access
token and put curl on PATH. Run `cargo run -p openfy-cli -- match-spotify "<link>"`
with an HTTPS open.spotify.com track, album or playlist link. The CLI requests
metadata from the Web API in a blocking worker, following pages by offset.
Use owned or collaborative playlists and grant playlist-read-private for
private playlists. Supply a fresh token after expiration.

Run `cargo run -p openfy-cli -- match-spotify metadata.json` after indexing.
The command opens the existing database read-only and reports local IDs,
missing tracks and ambiguous matches in input order. Supply a track object,
an album or playlist with tracks.items, or an items page (item or track wrappers).
Pages with a next link and unavailable entries produce errors. This command
uses local metadata only and requires no account or external executable.

Phase 2 prioritizes offline CSV and JSON imports. The Web API integration is deferred.

- Use OAuth 2.0 Authorization Code with PKCE S256, the system browser, random state and a registered redirect URI.
- Start at /authorize and exchange the code and verifier at /api/token without a client secret. Store refresh tokens in Keychain or Keystore.
- Request playlist-read-private for private playlists and playlist-read-collaborative only when needed.
- Before implementation, verify Developer Mode restrictions, the owner Premium requirement, eligible accounts and available fields.
- Confirm GET /me/playlists and GET /playlists/{playlist_id}/items for owned and collaborative playlists.
- Paginate results. Cache privately by account and snapshot_id until sign-out.
- Limit concurrency, honor Retry-After on HTTP 429 and refresh once on HTTP 401.

[Playlist items](https://developer.spotify.com/documentation/web-api/reference/get-playlists-items) · [PKCE](https://developer.spotify.com/documentation/web-api/tutorials/code-pkce-flow)
