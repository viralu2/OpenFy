use openfy_core::{Library, MatchResult, Playlist};
use std::{
    collections::BTreeSet,
    path::Path,
    sync::{Arc, Mutex, MutexGuard},
};

uniffi::setup_scaffolding!();

#[cfg(test)]
mod tests;

#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum LibraryError {
    #[error("Invalid argument")]
    InvalidArgument,
    #[error("Playlist already exists")]
    AlreadyExists,
    #[error("Track, playlist or position missing")]
    NotFound,
    #[error("Unsupported schema")]
    Schema,
    #[error("Database: {message}")]
    Database { message: String },
    #[error("File: {message}")]
    File { message: String },
    #[error("Invalid data: {message}")]
    InvalidData { message: String },
    #[error("Worker unavailable")]
    Worker,
}
type Result<T> = std::result::Result<T, LibraryError>;
impl From<openfy_core::Error> for LibraryError {
    fn from(error: openfy_core::Error) -> Self {
        use openfy_core::Error::*;
        let message = error.to_string();
        match error {
            Sql(_) => Self::Database { message },
            Io(_) => Self::File { message },
            Schema => Self::Schema,
            Worker(_) => Self::Worker,
            Csv(_) | Json(_) | Playlist(_) => Self::InvalidData { message },
        }
    }
}

#[derive(uniffi::Record)]
pub struct Track {
    pub id: i64,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub album_artist: String,
    pub duration_ms: Option<i64>,
    pub codec: Option<String>,
    pub bitrate_kbps: Option<u32>,
    pub added_at: Option<i64>,
    pub gain_db: Option<f32>,
    pub sample_rate: Option<u32>,
    pub isrc: Option<String>,
    pub path: String,
    pub cover: Option<String>,
    pub favorite: bool,
}
#[derive(uniffi::Record)]
pub struct Album {
    pub title: String,
    pub artist: String,
}
#[derive(uniffi::Record)]
pub struct LocalPlaylist {
    pub name: String,
    pub track_ids: Vec<i64>,
}
#[derive(uniffi::Record)]
pub struct ScanReport {
    pub indexed: i64,
    pub errors: Vec<String>,
}
#[derive(Default, uniffi::Record)]
pub struct ImportReport {
    pub isrc: i64,
    pub metadata: i64,
    pub ambiguous: i64,
    pub missing: i64,
}

fn display(path: String) -> String {
    if let Some(network) = path.strip_prefix(r"\\?\UNC\") {
        return format!(r"\\{network}");
    }
    path.strip_prefix(r"\\?\").map(String::from).unwrap_or(path)
}

#[derive(uniffi::Object)]
pub struct MusicLibrary {
    db: Mutex<Library>,
    cache: String,
}

fn valid(value: &str) -> Result<()> {
    if value.trim().is_empty() || value.contains('\0') {
        return Err(LibraryError::InvalidArgument);
    }
    Ok(())
}

impl MusicLibrary {
    fn lock(&self) -> Result<MutexGuard<'_, Library>> {
        self.db.lock().map_err(|_| LibraryError::Worker)
    }
}

fn exists(db: &Library, name: &str) -> Result<bool> {
    Ok(db.has_playlist(name)?)
}

#[uniffi::export]
impl MusicLibrary {
    #[uniffi::constructor]
    pub fn new(database: String, cache: String) -> Result<Arc<Self>> {
        valid(&database)?;
        valid(&cache)?;
        std::fs::create_dir_all(&cache).map_err(openfy_core::Error::from)?;
        Ok(Arc::new(Self {
            db: Mutex::new(Library::open(&database)?),
            cache,
        }))
    }
    pub fn snapshot(&self, path: String) -> Result<()> {
        Ok(self.lock()?.snapshot(&path)?)
    }
    pub fn restore(&self, path: String) -> Result<()> {
        Ok(self.lock()?.restore(&path)?)
    }
    pub fn scan(&self, folder: String) -> Result<ScanReport> {
        valid(&folder)?;
        let db = self.lock()?;
        let report = openfy_core::scan_folder(&db, folder, self.cache.clone())?;
        Ok(ScanReport {
            indexed: report.indexed as i64,
            errors: report.errors.into_iter().map(display).collect(),
        })
    }
    pub fn tracks(&self) -> Result<Vec<Track>> {
        self.search(String::new())
    }
    pub fn search(&self, query: String) -> Result<Vec<Track>> {
        Ok(self
            .lock()?
            .search_with_favorites(&query)?
            .into_iter()
            .map(|(id, t, favorite)| Track {
                id,
                title: t.song.title,
                artist: t.song.artist,
                album: t.album,
                album_artist: t.album_artist,
                duration_ms: t.song.duration_ms,
                codec: Some(t.codec).filter(|name| !name.is_empty()),
                bitrate_kbps: t.bitrate.filter(|&value| value > 0),
                added_at: t.added_at,
                gain_db: t.gain_db,
                sample_rate: t.sample_rate,
                isrc: t.song.isrc,
                path: display(t.path),
                cover: t.cover.map(display),
                favorite,
            })
            .collect())
    }
    pub fn albums(&self) -> Result<Vec<Album>> {
        let keys: BTreeSet<_> = self
            .tracks()?
            .into_iter()
            .filter(|t| !t.album.trim().is_empty())
            .map(|t| {
                let artist = if t.album_artist.trim().is_empty() {
                    t.artist
                } else {
                    t.album_artist
                };
                (t.album, artist)
            })
            .collect();
        Ok(keys
            .into_iter()
            .map(|(title, artist)| Album { title, artist })
            .collect())
    }
    pub fn artists(&self) -> Result<Vec<String>> {
        let names: BTreeSet<_> = self
            .tracks()?
            .into_iter()
            .flat_map(|t| [t.artist, t.album_artist])
            .filter(|s| !s.trim().is_empty())
            .collect();
        Ok(names.into_iter().collect())
    }
    pub fn set_favorite(&self, id: i64, on: bool) -> Result<()> {
        if !self.lock()?.favorite(id, on)? {
            return Err(LibraryError::NotFound);
        }
        Ok(())
    }
    pub fn playlists(&self) -> Result<Vec<LocalPlaylist>> {
        Ok(self
            .lock()?
            .playlists()?
            .into_iter()
            .map(|p| LocalPlaylist {
                name: p.name,
                track_ids: p.tracks,
            })
            .collect())
    }
    pub fn create_playlist(&self, name: String) -> Result<()> {
        valid(&name)?;
        let mut db = self.lock()?;
        if exists(&db, &name)? {
            return Err(LibraryError::AlreadyExists);
        }
        db.save(&Playlist {
            name,
            tracks: vec![],
        })?;
        Ok(())
    }
    pub fn delete_playlist(&self, name: String) -> Result<()> {
        if !self.lock()?.delete_playlist(&name)? {
            return Err(LibraryError::NotFound);
        }
        Ok(())
    }
    pub fn rename_playlist(&self, name: String, new_name: String) -> Result<()> {
        valid(&new_name)?;
        let mut db = self.lock()?;
        if !exists(&db, &name)? {
            return Err(LibraryError::NotFound);
        }
        if name == new_name {
            return Ok(());
        }
        if exists(&db, &new_name)? {
            return Err(LibraryError::AlreadyExists);
        }
        db.rename_playlist(&name, &new_name)?;
        Ok(())
    }
    pub fn add_track(&self, name: String, id: i64) -> Result<()> {
        let mut db = self.lock()?;
        if !exists(&db, &name)? || !db.has_track(id)? {
            return Err(LibraryError::NotFound);
        }
        let mut list = db.playlist(&name)?;
        list.tracks.push(id);
        db.save(&list)?;
        Ok(())
    }
    pub fn remove_track(&self, name: String, position: i32) -> Result<()> {
        let mut db = self.lock()?;
        let mut list = db.playlist(&name)?;
        let index = usize::try_from(position).map_err(|_| LibraryError::InvalidArgument)?;
        if index >= list.tracks.len() {
            return Err(LibraryError::NotFound);
        }
        list.tracks.remove(index);
        db.save(&list)?;
        Ok(())
    }
    pub fn missing_tracks(&self, path: String, name: String) -> Result<Vec<String>> {
        let songs = openfy_core::read_playlist(Path::new(&path), &name)?;
        let db = self.lock()?;
        let mut missing = Vec::new();
        for song in songs {
            if matches!(db.resolve(&song)?, MatchResult::Missing) {
                missing.push(format!("{} — {}", song.artist, song.title));
            }
        }
        Ok(missing)
    }

    pub fn import_playlist(&self, path: String, name: String) -> Result<ImportReport> {
        valid(&name)?;
        valid(&path)?;
        let songs = openfy_core::read_playlist(Path::new(&path), &name)?;
        let mut db = self.lock()?;
        let mut report = ImportReport::default();
        let mut tracks = Vec::new();
        for song in songs {
            match db.resolve(&song)? {
                MatchResult::Isrc(id) => {
                    report.isrc += 1;
                    tracks.push(id);
                }
                MatchResult::Metadata(id) => {
                    report.metadata += 1;
                    tracks.push(id);
                }
                MatchResult::Ambiguous => report.ambiguous += 1,
                MatchResult::Missing => report.missing += 1,
            }
        }
        db.save(&Playlist { name, tracks })?;
        Ok(report)
    }
}
