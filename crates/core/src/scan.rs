use crate::{Library,Result,Song,Track};
use lofty::{prelude::*,tag::ItemKey};
use std::{fs,path::Path};
use walkdir::WalkDir;

fn read(path:&Path,cache:&Path)->std::result::Result<Track,Box<dyn std::error::Error>>{
    let audio=lofty::read_from_path(path)?;
    let props=audio.properties();
    let mut track=Track{
        path:path.to_str().ok_or("Path is not valid Unicode")?.into(),
        codec:format!("{:?}",audio.file_type()),
        bitrate:props.audio_bitrate().filter(|&value| value > 0),
        sample_rate:props.sample_rate().filter(|&value| value > 0),
        hash:blake3::Hasher::new().update_reader(fs::File::open(path)?)?.finalize().to_string(),
        song:Song{
            title:path.file_stem().unwrap_or_default().to_string_lossy().into_owned(),
            duration_ms:Some(props.duration().as_millis().try_into()?),
            ..Default::default()
        },
        ..Default::default()
    };
    if let Some(tag)=audio.primary_tag().or_else(||audio.first_tag()){
        if let Some(title)=tag.title(){
            track.song.title=title.into_owned();
        }
        track.song.artist=tag.artist().unwrap_or_default().into_owned();
        track.album=tag.album().unwrap_or_default().into_owned();
        track.album_artist=tag.get_string(ItemKey::AlbumArtist).unwrap_or_default().into();
        track.gain_db = tag.get_string(ItemKey::ReplayGainTrackGain)
            .and_then(|value| value.split_whitespace().next()?.parse::<f32>().ok())
            .filter(|gain| gain.is_finite());
        track.number=tag.track();
        track.year=tag.get_string(ItemKey::RecordingDate)
            .or_else(||tag.get_string(ItemKey::Year))
            .and_then(|date|date.get(..4)?.parse().ok());
        track.song.isrc=tag.get_string(ItemKey::Isrc).map(String::from);
        if let Some(pic)=tag.pictures().first(){
            let dest=cache.join(blake3::hash(pic.data()).to_string());
            if !dest.exists(){
                fs::write(&dest,pic.data())?;
            }
            track.cover=Some(dest.to_string_lossy().into_owned());
        }
    }
    Ok(track)
}
#[derive(Debug,Default)]
pub struct Report {
    pub indexed:usize,
    pub errors:Vec<String>,
}
pub fn index_download(db: &Library, path: &Path, isrc: &str) -> Result<()> {
    let path = path.canonicalize()?;
    let cache = Path::new("covers");
    fs::create_dir_all(cache)?;
    let track = read(&path, cache).map_err(|e| std::io::Error::other(e.to_string()))?;
    if !track.song.isrc.as_deref().is_some_and(|tag| tag.eq_ignore_ascii_case(isrc)) {
        return Err(std::io::Error::other("Audio ISRC tag missing or mismatched").into());
    }
    db.upsert(&track)?;
    Ok(())
}
pub async fn scan(database:String,folder:String,cache:String)->Result<Report>{
    tokio::task::spawn_blocking(move || scan_folder(&Library::open(&database)?,folder,cache)).await?
}

pub fn scan_folder(db:&Library,folder:String,cache:String)->Result<Report>{
        let root=fs::canonicalize(folder)?;
        fs::create_dir_all(&cache)?;
        let mut report=Report::default();
        for entry in WalkDir::new(root){
            let entry=match entry{
                Ok(e)=>e,
                Err(e)=>{report.errors.push(e.to_string());continue;}
            };
            let path=entry.path();
            let ext=path.extension().and_then(|s|s.to_str()).unwrap_or_default().to_ascii_lowercase();
            if !entry.file_type().is_file() || !matches!(ext.as_str(),"flac"|"m4a"|"mp3"|"ogg"|"wav"){
                continue;
            }
            match read(path,Path::new(&cache)){
                Ok(track)=>{
                    db.upsert(&track)?;
                    report.indexed+=1;
                }
                Err(e)=>report.errors.push(format!("{} : {e}",path.display())),
            }
        }
        Ok(report)
}
