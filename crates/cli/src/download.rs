use openfy_core::{Library, MatchResult, Result, Song, index_download};
use std::io::Error;
use std::path::Path;
use std::process::{Command, Stdio};
use std::{collections::HashMap, fs};

fn sources(data: &str) -> Result<HashMap<String, &str>> {
    let mut entries = HashMap::new();
    for line in data.lines().filter(|line| !line.trim().is_empty()) {
        let fields = line.split_whitespace().collect::<Vec<_>>();
        let ["CC0-1.0", code, url] = fields.as_slice() else {
            return Err(Error::other("Expected CC0-1.0 ISRC HTTPS_URL").into());
        };
        if code.len() != 12
            || !code.bytes().all(|b| b.is_ascii_alphanumeric())
            || !url.starts_with("https://")
            || url.contains(['{', '}', '[', ']'])
            || entries.insert(code.to_ascii_uppercase(), *url).is_some()
        {
            return Err(Error::other("Invalid or duplicate catalog entry").into());
        }
    }
    Ok(entries)
}

fn download(db: &Library, folder: &Path, code: &str, url: &str) -> Result<()> {
    let path = folder.join(format!("{code}.mp3"));
    let temp = folder.join(format!("{code}.part"));
    let file = fs::File::create_new(&temp)?;
    let result = (|| -> Result<()> {
        let status = Command::new("curl")
            .args([
                "-q",
                "--fail",
                "--silent",
                "--show-error",
                "--location",
                "--proto",
                "=https",
                "--max-time",
                "180",
                "--max-filesize",
                "104857600",
            ])
            .arg(url)
            .env_remove("SPOTIFY_ACCESS_TOKEN")
            .stdout(Stdio::from(file))
            .status()?;
        if !status.success() {
            return Err(Error::other("Audio transfer failed").into());
        }
        fs::hard_link(&temp, &path)?;
        if let Err(error) = index_download(db, &path, code) {
            fs::remove_file(&path)?;
            return Err(error);
        }
        Ok(())
    })();
    fs::remove_file(temp)?;
    result
}

pub fn run(db: &Library, songs: Vec<Song>, catalog: &str, folder: &Path) -> Result<()> {
    let data = fs::read_to_string(catalog)?;
    let entries = sources(&data)?;
    fs::create_dir_all(folder)?;
    let mut failed = 0;
    for song in songs {
        if !matches!(db.resolve(&song)?, MatchResult::Missing) {
            continue;
        }
        let code = song
            .isrc
            .as_deref()
            .unwrap_or_default()
            .to_ascii_uppercase();
        let Some(url) = entries.get(&code) else {
            eprintln!("No CC0 source: {} - {}", song.artist, song.title);
            continue;
        };
        match download(db, folder, &code, url) {
            Ok(()) => println!("Indexed {}", folder.join(format!("{code}.mp3")).display()),
            Err(error) => {
                failed += 1;
                eprintln!("{code}: {error}");
            }
        }
    }
    if failed > 0 {
        return Err(Error::other(format!("{failed} downloads failed")).into());
    }
    Ok(())
}

#[test]
fn catalog_validation() -> Result<()> {
    let row = "CC0-1.0 ABXYZ2700001 https://example.org/sample.mp3";
    assert_eq!(sources(row)?.len(), 1);
    assert!(sources(&format!("{row}\n{row}")).is_err());
    assert!(sources("CC0-1.0 ABXYZ2700001 file:///sample.mp3").is_err());
    Ok(())
}
