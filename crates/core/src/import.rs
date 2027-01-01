use crate::{Error, Result, Song};
use serde::Deserialize;
use std::path::Path;

pub fn read_playlist(path: &Path, name: &str) -> Result<Vec<Song>> {
    let bytes = std::fs::read(path)?;
    match path
        .extension()
        .and_then(|ext| ext.to_str())
        .map(str::to_ascii_lowercase)
        .as_deref()
    {
        Some("csv") => parse_csv(&bytes),
        Some("json") => parse_json(&bytes, name),
        _ => Err(Error::Playlist("Expected CSV or JSON".into())),
    }
}

#[derive(Deserialize)]
#[serde(untagged)]
enum Document {
    Simple(Vec<Song>),
    Spotify { playlists: Vec<Export> },
}

#[derive(Deserialize)]
struct Export {
    name: Option<String>,
    items: Vec<Item>,
}

#[derive(Deserialize)]
struct Item {
    track: Option<Song>,
}

fn parse_json(bytes: &[u8], name: &str) -> Result<Vec<Song>> {
    match serde_json::from_slice(bytes)? {
        Document::Simple(songs) => Ok(songs),
        Document::Spotify { playlists } => {
            let single = playlists.len() == 1;
            let mut selected = playlists
                .into_iter()
                .filter(|p| single || p.name.as_deref() == Some(name));
            let playlist = selected
                .next()
                .ok_or_else(|| Error::Playlist(format!("Playlist not found: {name}")))?;
            if selected.next().is_some() {
                return Err(Error::Playlist(format!("Ambiguous playlist name: {name}")));
            }
            Ok(playlist
                .items
                .into_iter()
                .filter_map(|item| item.track)
                .collect())
        }
    }
}

fn parse_csv(bytes: &[u8]) -> Result<Vec<Song>> {
    let mut reader = csv::ReaderBuilder::new()
        .trim(csv::Trim::All)
        .from_reader(bytes);
    let headers: Vec<_> = reader.headers()?.iter().map(crate::normalize).collect();
    let column = |names: &[&str]| headers.iter().position(|h| names.contains(&h.as_str()));
    let title = column(&["trackname", "title", "track", "titre"]);
    let artist = column(&["artistnames", "artistname", "artists", "artist", "artiste"]);
    let (Some(title), Some(artist)) = (title, artist) else {
        return Err(Error::Playlist("Title and artist columns are required".into()));
    };
    let duration = column(&["durationms", "trackdurationms", "dureems"]);
    let isrc = column(&["isrc"]);
    let mut songs = Vec::new();
    for row in reader.records() {
        let row = row?;
        let optional =
            |index: Option<usize>| index.and_then(|i| row.get(i)).filter(|v| !v.is_empty());
        let duration_ms = optional(duration)
            .map(|v| v.parse::<i64>())
            .transpose()
            .map_err(|_| Error::Playlist(format!("Invalid duration for {}", &row[title])))?;
        songs.push(Song {
            title: row[title].into(),
            artist: row[artist].into(),
            duration_ms,
            isrc: optional(isrc).map(String::from),
        });
    }
    Ok(songs)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn csv_quoted() -> Result<()> {
        let songs = parse_csv(include_bytes!("../../../examples/playlist_sample.csv"))?;
        assert_eq!(songs.len(), 2);
        assert_eq!(songs[0].title, "Summer, \"Midnight\"");
        assert_eq!(songs[0].artist, "Artist A, Artist B");
        assert_eq!(songs[0].duration_ms, Some(180000));
        assert_eq!(songs[0].isrc.as_deref(), Some("FRABC2700001"));
        assert_eq!(songs[1].duration_ms, None);
        assert!(parse_csv(b"artist,title\nA,B")?[0].isrc.is_none());
        Ok(())
    }

    #[test]
    fn spotify() -> Result<()> {
        let data = br#"{"playlists":[{"name":"a","items":[]},{"name":"b","items":[
            {"track":null},{"track":{"trackName":"T","artistName":"A","albumName":"X"}}]}]}"#;
        let songs = parse_json(data, "b")?;
        assert_eq!(songs.len(), 1);
        assert_eq!(songs[0].title, "T");
        assert_eq!(songs[0].artist, "A");
        assert!(parse_json(data, "c").is_err());
        assert_eq!(
            parse_json(br#"[{"title":"T","artist":"A"}]"#, "p")?.len(),
            1
        );
        Ok(())
    }
}
