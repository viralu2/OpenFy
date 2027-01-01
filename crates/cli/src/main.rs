use openfy_core::{Library, MatchResult, Playlist, Result, read_playlist, scan};
use std::path::Path;
mod spotify;
mod download;

fn display_path(path: &str) -> std::borrow::Cow<'_, str> {
    if let Some(network) = path.strip_prefix(r"\\?\UNC\") {
        return format!(r"\\{network}").into();
    }
    path.strip_prefix(r"\\?\").unwrap_or(path).into()
}

fn import(db: &mut Library, file: &str, name: &str) -> Result<()> {
    let songs = read_playlist(Path::new(file), name)?;
    let mut playlist = Playlist {
        name: name.into(),
        tracks: Vec::new(),
    };
    let mut isrc = 0;
    let mut metadata = 0;
    let mut missing = 0;
    let mut ambiguous = 0;
    for song in songs {
        match db.resolve(&song)? {
            MatchResult::Isrc(id) => {
                isrc += 1;
                playlist.tracks.push(id);
            }
            MatchResult::Metadata(id) => {
                metadata += 1;
                playlist.tracks.push(id);
            }
            MatchResult::Missing => missing += 1,
            MatchResult::Ambiguous => ambiguous += 1,
        }
    }
    db.save(&playlist)?;
    println!("{name} — {} tracks saved", playlist.tracks.len());
    println!(
        "Matched by ISRC: {isrc}\nMatched by title and artist: {metadata}\nMissing: {missing}\nAmbiguous: {ambiguous}"
    );
    Ok(())
}

#[test]
fn import_sample() -> Result<()> {
    use openfy_core::{Song, Track};
    let mut db = Library::open(":memory:")?;
    let id = db.upsert(&Track {
        song: Song {
            isrc: Some("FRABC2700001".into()),
            ..Default::default()
        },
        ..Default::default()
    })?;
    import(
        &mut db,
        concat!(
            env!("CARGO_MANIFEST_DIR"),
            "/../../examples/playlist_sample.csv"
        ),
        "Test",
    )?;
    assert_eq!(db.playlist("Test")?.tracks, vec![id]);
    Ok(())
}

#[test]
fn windows_paths() {
    assert_eq!(display_path(r"\\?\X:\Café"), r"X:\Café");
    assert_eq!(
        display_path(r"\\?\UNC\server\share"),
        r"\\server\share"
    );
    assert_eq!(display_path("/music"), "/music");
}

#[tokio::main]
async fn main() -> Result<()> {
    let args: Vec<_> = std::env::args().skip(1).collect();
    let database = String::from("openfy.db");
    if let [cmd, value] = args.as_slice()
        && cmd == "scan"
    {
        let report = scan(database, value.clone(), "covers".into()).await?;
        println!("Files indexed: {}", report.indexed);
        for error in report.errors {
            eprintln!("{}", display_path(&error));
        }
        return Ok(());
    }
    tokio::task::spawn_blocking(move ||->Result<()>{
        match args.as_slice(){
            [cmd,file,flag,name] if cmd=="import-playlist" && flag=="--name" && !name.trim().is_empty()=>{
                import(&mut Library::open(&database)?,file,name)?;
            }
            [cmd,link,catalog,folder] if cmd=="download-missing"=>{
                let songs = openfy_core::spotify_link(link, spotify::fetch)?;
                download::run(&Library::open(&database)?, songs, catalog, Path::new(folder))?;
            }
            [cmd,file] if cmd=="match-spotify"=>{
                let db = Library::open_read_only(&database)?;
                let songs = if file.contains("://") {
                    openfy_core::spotify_link(file, spotify::fetch)?
                } else {
                    openfy_core::read_spotify(Path::new(file))?
                };
                for song in songs {
                    println!("{} - {} {:?}", song.artist, song.title, db.resolve(&song)?);
                }
            }
            [cmd,value] if cmd=="search"=>for (id,t) in Library::open(&database)?.search(value)?{
                println!("{id} {} - {} [{}]",t.song.artist,t.song.title,display_path(&t.path));
            },
            [cmd,value] if cmd=="match"=>{
                let db=Library::open(&database)?;
                let songs=read_playlist(Path::new(value),"")?;
                for song in songs{
                    println!("{} - {} {:?}",song.artist,song.title,db.resolve(&song)?);
                }
            }
            _=>return Err(std::io::Error::other("scan <folder> | search <text> | match <playlist.json> | import-playlist <file.csv|json> --name <name>").into()),
        }
        Ok(())
    }).await?
}
