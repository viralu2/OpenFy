use crate::{Error, Result, Song};
use serde_json::Value;
use std::path::Path;

pub fn read_spotify(path: &Path) -> Result<Vec<Song>> {
    let document: Value = serde_json::from_slice(&std::fs::read(path)?)?;
    parse(&document, false)
}

fn parse(document: &Value, paginated: bool) -> Result<Vec<Song>> {
    let page = document.get("tracks").unwrap_or(document);
    if !paginated && page.get("next").is_some_and(|next| !next.is_null()) {
        return Err(Error::Playlist("Incomplete Spotify page".into()));
    }
    let rows = match page.get("items") {
        Some(Value::Array(items)) => items.as_slice(),
        Some(_) => return Err(Error::Playlist("Expected an items array".into())),
        None => std::slice::from_ref(page),
    };
    rows.iter()
        .enumerate()
        .map(|(index, row)| {
            let track = row.get("item").or_else(|| row.get("track")).unwrap_or(row);
            let invalid = || Error::Playlist(format!("Invalid or unavailable track {}", index + 1));
            if track.get("type").is_some_and(|kind| kind != "track") {
                return Err(invalid());
            }
            let title = track["name"]
                .as_str()
                .filter(|s| !s.trim().is_empty())
                .ok_or_else(invalid)?;
            let artists = track["artists"]
                .as_array()
                .filter(|a| !a.is_empty())
                .ok_or_else(invalid)?;
            let names = artists
                .iter()
                .map(|artist| {
                    artist["name"]
                        .as_str()
                        .filter(|s| !s.trim().is_empty())
                        .ok_or_else(invalid)
                })
                .collect::<Result<Vec<_>>>()?;
            Ok(Song {
                title: title.into(),
                artist: names.join(", "),
                duration_ms: track["duration_ms"].as_i64(),
                isrc: track["external_ids"]["isrc"].as_str().map(String::from),
            })
        })
        .collect()
}

pub fn spotify_link(
    link: &str,
    mut fetch: impl FnMut(&str) -> Result<Vec<u8>>,
) -> Result<Vec<Song>> {
    let invalid =
        || Error::Playlist("Expected an open.spotify.com track, album or playlist link".into());
    let path = link
        .split(['?', '#'])
        .next()
        .and_then(|url| url.strip_prefix("https://open.spotify.com/"))
        .ok_or_else(invalid)?;
    let mut parts = path.trim_end_matches('/').split('/');
    let first = parts.next().ok_or_else(invalid)?;
    let kind = if first.starts_with("intl-") {
        parts.next().ok_or_else(invalid)?
    } else {
        first
    };
    let id = parts.next().ok_or_else(invalid)?;
    if parts.next().is_some() || id.len() != 22 || !id.bytes().all(|b| b.is_ascii_alphanumeric()) {
        return Err(invalid());
    }
    let endpoint = match kind {
        "track" => format!("tracks/{id}"),
        "album" => format!("albums/{id}/tracks"),
        "playlist" => format!("playlists/{id}/items"),
        _ => return Err(invalid()),
    };
    let mut songs = Vec::new();
    loop {
        let route = if kind == "track" {
            endpoint.clone()
        } else {
            format!("{endpoint}?limit=50&offset={}", songs.len())
        };
        let page: Value = serde_json::from_slice(&fetch(&route)?)?;
        if kind == "track" {
            return parse(&page, false);
        }
        if !page["items"].is_array() {
            return Err(Error::Playlist("Missing Spotify items".into()));
        }
        let batch = parse(&page, true)?;
        let done = page["next"].is_null();
        if !done && (batch.is_empty() || songs.len() >= 10000) {
            return Err(Error::Playlist("Invalid Spotify pagination".into()));
        }
        songs.extend(batch);
        if done {
            return Ok(songs);
        }
    }
}

#[test]
fn link_pages() -> Result<()> {
    let mut routes = Vec::new();
    let songs = spotify_link(
        "https://open.spotify.com/intl-fr/playlist/0123456789012345678901?si=test",
        |route| {
            routes.push(route.to_owned());
            let next = (routes.len() == 1).then_some("more");
            Ok(serde_json::to_vec(
                &serde_json::json!({"next":next,"items":[{"item":{"name":"Sample","artists":[{"name":"Artist"}]}}]}),
            )?)
        },
    )?;
    assert_eq!(songs.len(), 2);
    assert!(routes[1].ends_with("offset=1"));
    Ok(())
}

#[test]
fn spotify_shapes() -> Result<()> {
    use serde_json::json;
    let track = json!({"name":"Example","artists":[{"name":"Artist"}],"external_ids":{"isrc":"ABXYZ2700001"}});
    for data in [
        track.clone(),
        json!({"tracks":{"items":[track]}}),
        json!({"items":[{"item":track},{"track":track}]}),
    ] {
        let songs = parse(&data, false)?;
        assert_eq!(songs[0].isrc.as_deref(), Some("ABXYZ2700001"));
    }
    assert!(parse(&json!({"items":[{"item":null}]}), false).is_err());
    assert!(parse(&json!({"items":[],"next":"more"}), false).is_err());
    Ok(())
}
