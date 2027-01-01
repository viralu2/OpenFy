use super::*;
use std::fs;

#[test]
fn missing_tracks_preview() -> Result<()> {
    let api = fixture("preview")?;
    let file = std::env::temp_dir().join(format!("preview-{}.csv", std::process::id()));
    fs::write(&file, "title,artist,isrc\nSample,Artist,ABC\nAbsent,Artist,\n")
        .map_err(|e| LibraryError::File { message: e.to_string() })?;
    let result = api.missing_tracks(file.to_string_lossy().into_owned(), String::new());
    let _ = fs::remove_file(file);
    assert_eq!(result?, ["Artist — Absent"]);
    assert!(api.playlists()?.is_empty());
    Ok(())
}

fn fixture(label: &str) -> Result<Arc<MusicLibrary>> {
    let cache = std::env::temp_dir().join(format!("openfy-{label}-{}", std::process::id()));
    let api = MusicLibrary::new(":memory:".into(), cache.to_string_lossy().into_owned())?;
    api.lock()?.upsert(&openfy_core::Track {
        song: openfy_core::Song {
            title: "Café".into(),
            artist: "Test Artist".into(),
            isrc: Some("ABC".into()),
            ..Default::default()
        },
        path: r"\\?\X:\track.flac".into(),
        album: "Sun".into(),
        codec: "Flac".into(),
        bitrate: Some(980),
        sample_rate: Some(44100),
        ..Default::default()
    })?;
    Ok(api)
}

#[test]
fn catalog_and_playlists() -> Result<()> {
    let api = fixture("catalog")?;
    let track = &api.search("cafe".into())?[0];
    assert_eq!(track.path, r"X:\track.flac");
    assert_eq!(api.albums()?[0].artist, "Test Artist");
    assert_eq!(api.artists()?, ["Test Artist"]);
    assert_eq!(track.codec.as_deref(), Some("Flac"));
    assert_eq!(track.bitrate_kbps, Some(980));
    assert_eq!(track.sample_rate, Some(44100));
    api.set_favorite(track.id, true)?;
    assert!(api.tracks()?[0].favorite);
    let name = String::from("Mix");
    api.create_playlist(name.clone())?;
    assert!(matches!(
        api.create_playlist(name.clone()),
        Err(LibraryError::AlreadyExists)
    ));
    api.add_track(name.clone(), track.id)?;
    api.add_track(name.clone(), track.id)?;
    api.remove_track(name.clone(), 0)?;
    api.rename_playlist(name, "New".into())?;
    assert_eq!(api.playlists()?[0].track_ids, [track.id]);
    api.delete_playlist("New".into())?;
    assert!(api.playlists()?.is_empty());
    assert!(matches!(
        api.set_favorite(-1, true),
        Err(LibraryError::NotFound)
    ));
    Ok(())
}

#[test]
fn scan_and_import() -> std::result::Result<(), Box<dyn std::error::Error>> {
    let api = fixture("import")?;
    assert_eq!(api.scan(api.cache.clone())?.indexed, 0);
    let path = Path::new(&api.cache).join("mix.json");
    fs::write(
        &path,
        r#"[{"title":"X","artist":"Y","isrc":"ABC"},{"title":"cafe","artist":"test artist"},{"title":"unknown","artist":"Test Artist"}]"#,
    )?;
    let report = api.import_playlist(path.to_string_lossy().into_owned(), "Mix".into())?;
    assert_eq!(
        (
            report.isrc,
            report.metadata,
            report.missing,
            report.ambiguous
        ),
        (1, 1, 1, 0)
    );
    assert_eq!(api.playlists()?[0].track_ids.len(), 2);
    fs::remove_file(path)?;
    Ok(())
}
