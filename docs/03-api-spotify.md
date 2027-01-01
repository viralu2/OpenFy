# Planned Spotify import [[05-roadmap]]

Phase 2 prioritizes offline CSV and JSON imports. The Web API integration is deferred.

- Use OAuth 2.0 Authorization Code with PKCE S256, the system browser, random state and a registered redirect URI.
- Start at /authorize and exchange the code and verifier at /api/token without a client secret. Store refresh tokens in Keychain or Keystore.
- Request playlist-read-private for private playlists and playlist-read-collaborative only when needed.
- Before implementation, verify Developer Mode restrictions, the owner Premium requirement, eligible accounts and available fields.
- Confirm GET /me/playlists and GET /playlists/{playlist_id}/items for owned and collaborative playlists.
- Paginate results. Cache privately by account and snapshot_id until sign-out.
- Limit concurrency, honor Retry-After on HTTP 429 and refresh once on HTTP 401.

[Playlist items](https://developer.spotify.com/documentation/web-api/reference/get-playlists-items) · [PKCE](https://developer.spotify.com/documentation/web-api/tutorials/code-pkce-flow)
