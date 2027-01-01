mod import;
mod spotify;
pub use spotify::{read_spotify, spotify_link};
pub use import::read_playlist;
mod scan;
pub use scan::index_download;
pub use scan::{scan,scan_folder};
use rusqlite::{Connection, params};
use serde::{Deserialize, Serialize};
use unicode_normalization::{UnicodeNormalization, char::is_combining_mark};

#[derive(Debug,thiserror::Error)]
pub enum Error {
    #[error(transparent)]
    Sql(#[from] rusqlite::Error),
    #[error(transparent)]
    Io(#[from] std::io::Error),
    #[error(transparent)]
    Json(#[from] serde_json::Error),
    #[error(transparent)]
    Csv(#[from] csv::Error),
    #[error("Playlist: {0}")]
    Playlist(String),
    #[error(transparent)]
    Worker(#[from] tokio::task::JoinError),
    #[error("Unsupported schema")]
    Schema,
}
pub type Result<T> = std::result::Result<T,Error>;

#[derive(Debug,Default,Deserialize,Serialize)]
pub struct Song {
    #[serde(alias="trackName")]
    pub title:String,
    #[serde(alias="artistName")]
    pub artist:String,
    #[serde(alias="durationMs")]
    pub duration_ms:Option<i64>,
    pub isrc:Option<String>,
}
#[derive(Debug,Default,Serialize,Deserialize)]
pub struct Track {
    pub path:String,
    pub song:Song,
    pub album:String,
    pub album_artist:String,
    pub number:Option<u32>,
    pub year:Option<u32>,
    pub bitrate:Option<u32>,
    #[serde(default)]
    pub added_at: Option<i64>,
    pub gain_db: Option<f32>,
    pub sample_rate:Option<u32>,
    pub codec:String,
    pub cover:Option<String>,
    pub hash:String,
}
pub struct Playlist {
    pub name:String,
    pub tracks:Vec<i64>,
}
#[derive(Debug,PartialEq)]
pub enum MatchResult {
    Isrc(i64),
    Metadata(i64),
    Missing,
    Ambiguous,
}
pub fn normalize(value:&str)->String {
    value.nfkd().filter(|c| !is_combining_mark(*c))
        .flat_map(char::to_lowercase).filter(|c| c.is_alphanumeric()).collect()
}
fn code(song:&Song)->Option<String>{
    song.isrc.as_deref().map(normalize).filter(|s| !s.is_empty())
}
pub struct Library(Connection);
impl Library {
    pub fn open(path:&str)->Result<Self>{
        let db=Connection::open(path)?;
        db.execute_batch("PRAGMA foreign_keys=ON; BEGIN IMMEDIATE;")?;
        match db.query_row("PRAGMA user_version",[],|r|r.get::<_,i64>(0))? {
            0=>db.execute_batch(include_str!("schema.sql"))?,
            1=>(),
            _=>return Err(Error::Schema),
        }
        db.execute_batch("COMMIT")?;
        Ok(Self(db))
    }
    pub fn open_read_only(path: &str) -> Result<Self> {
        let db = Connection::open_with_flags(path, rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY)?;
        if db.query_row("PRAGMA user_version", [], |row| row.get::<_, i64>(0))? != 1 {
            return Err(Error::Schema);
        }
        Ok(Self(db))
    }
    pub fn snapshot(&self, path: &str) -> Result<()> {
        self.0.execute("VACUUM INTO ?", [path])?;
        Ok(())
    }

    pub fn restore(&mut self, path: &str) -> Result<()> {
        let source = Self::open_read_only(path)?;
        if source.0.query_row("PRAGMA integrity_check", [], |row| row.get::<_, String>(0))? != "ok" {
            return Err(Error::Schema);
        }
        let tx = self.0.transaction()?;
        tx.execute_batch("DELETE FROM playlists; DELETE FROM tracks;")?;
        let mut tracks = source.0.prepare("SELECT id,path,data,favorite FROM tracks")?;
        let mut rows = tracks.query([])?;
        while let Some(row) = rows.next()? {
            let track: Track = serde_json::from_str(&row.get::<_, String>(2)?)?;
            if track.path != row.get::<_, String>(1)? {
                return Err(Error::Schema);
            }
            tx.execute("INSERT INTO tracks(id,path,data,title,artist,hash,terms,favorite)
                VALUES(?,?,'','','','','',?)",
                params![row.get::<_,i64>(0)?,track.path,row.get::<_,i64>(3)?])?;
            tx.execute("UPDATE tracks SET data=? WHERE path=?",
                params![serde_json::to_string(&track)?,track.path])?;
            // Rebuild search fields using the current normalization rules.
            Self::write_track(&tx, &track)?;
        }
        let mut names = source.0.prepare("SELECT name FROM playlists")?;
        for name in names.query_map([], |row| row.get::<_,String>(0))? {
            tx.execute("INSERT INTO playlists VALUES(?)", [name?])?;
        }
        let mut entries = source.0.prepare("SELECT name,pos,track FROM entries")?;
        let mut rows = entries.query([])?;
        while let Some(row) = rows.next()? {
            tx.execute("INSERT INTO entries VALUES(?,?,?)",
                params![row.get::<_,String>(0)?,row.get::<_,i64>(1)?,row.get::<_,i64>(2)?])?;
        }
        tx.commit()?;
        Ok(())
    }

    pub fn upsert(&self,t:&Track)->Result<i64>{
        Self::write_track(&self.0,t)
    }
    fn write_track(db: &Connection,t:&Track)->Result<i64>{
        let title=normalize(&t.song.title);
        let artist=normalize(&t.song.artist);
        let terms=format!("{} {} {} {}",title,artist,normalize(&t.album),normalize(&t.album_artist));
        Ok(db.query_row("INSERT INTO tracks(path,data,title,artist,ms,isrc,hash,terms)
            VALUES(?,json_set(?, '$.added_at', unixepoch()),?,?,?,?,?,?) ON CONFLICT(path) DO UPDATE SET
            data=json_set(excluded.data, '$.added_at',
                coalesce(json_extract(tracks.data,'$.added_at'),unixepoch())),title=excluded.title,artist=excluded.artist,ms=excluded.ms,
            isrc=excluded.isrc,hash=excluded.hash,terms=excluded.terms RETURNING id",
            params![t.path,serde_json::to_string(t)?,title,artist,t.song.duration_ms,code(&t.song),t.hash,terms],
            |r|r.get(0))?)
    }
    pub fn search(&self,q:&str)->Result<Vec<(i64,Track)>>{
        Ok(self.search_with_favorites(q)?.into_iter().map(|(id,t,_)|(id,t)).collect())
    }
    pub fn search_with_favorites(&self,q:&str)->Result<Vec<(i64,Track,bool)>>{
        let mut stmt=self.0.prepare("SELECT id,data,favorite FROM tracks WHERE instr(terms,?) ORDER BY title,id")?;
        let rows=stmt.query_map([normalize(q)],|r|Ok((r.get(0)?,r.get::<_,String>(1)?,r.get(2)?)))?;
        rows.map(|row|{
            let (id,data,favorite)=row?;
            Ok((id,serde_json::from_str(&data)?,favorite))
        }).collect()
    }
    pub fn duplicates(&self)->Result<Vec<(i64,i64,bool)>>{
        let mut stmt=self.0.prepare("SELECT a.id,b.id,a.hash=b.hash AND a.hash<>'' FROM tracks a
            JOIN tracks b ON a.id<b.id AND ((a.hash<>'' AND a.hash=b.hash)
            OR (a.title<>'' AND a.artist<>'' AND a.title=b.title AND a.artist=b.artist AND abs(a.ms-b.ms)<=2000))")?;
        Ok(stmt.query_map([],|r|Ok((r.get(0)?,r.get(1)?,r.get(2)?)))?.collect::<rusqlite::Result<_>>()?)
    }
    pub fn favorite(&self,id:i64,on:bool)->Result<bool>{
        Ok(self.0.execute("UPDATE tracks SET favorite=? WHERE id=?",(on,id))? != 0)
    }
    pub fn has_track(&self,id:i64)->Result<bool>{
        Ok(self.0.query_row("SELECT EXISTS(SELECT 1 FROM tracks WHERE id=?)",[id],|row|row.get(0))?)
    }
    pub fn has_playlist(&self,name:&str)->Result<bool>{
        Ok(self.0.query_row("SELECT EXISTS(SELECT 1 FROM playlists WHERE name=?)",[name],|row|row.get(0))?)
    }
    pub fn playlists(&self)->Result<Vec<Playlist>>{
        let mut stmt=self.0.prepare("SELECT name,track FROM playlists LEFT JOIN entries USING(name) ORDER BY name,pos")?;
        let mut lists=Vec::<Playlist>::new();
        let mut rows=stmt.query([])?;
        while let Some(row)=rows.next()? {
            let name:String=row.get(0)?;
            if lists.last().is_none_or(|p|p.name!=name){
                lists.push(Playlist{name,tracks:Vec::new()});
            }
            if let (Some(list),Some(id))=(lists.last_mut(),row.get::<_,Option<i64>>(1)?){
                list.tracks.push(id);
            }
        }
        Ok(lists)
    }
    pub fn delete_playlist(&self,name:&str)->Result<bool>{
        Ok(self.0.execute("DELETE FROM playlists WHERE name=?",[name])?!=0)
    }
    pub fn rename_playlist(&mut self,old:&str,new:&str)->Result<()>{
        let tx=self.0.transaction()?;
        tx.execute("INSERT INTO playlists(name) VALUES(?)",[new])?;
        tx.execute("UPDATE entries SET name=? WHERE name=?",(new,old))?;
        if tx.execute("DELETE FROM playlists WHERE name=?",[old])?==0 {
            return Err(Error::Playlist(old.into()));
        }
        tx.commit()?;
        Ok(())
    }
    pub fn save(&mut self,p:&Playlist)->Result<()>{
        let tx=self.0.transaction()?;
        tx.execute("INSERT OR IGNORE INTO playlists(name) VALUES(?)",[&p.name])?;
        tx.execute("DELETE FROM entries WHERE name=?",[&p.name])?;
        for (pos,id) in p.tracks.iter().enumerate(){
            tx.execute("INSERT INTO entries VALUES(?,?,?)",params![p.name,pos as i64,id])?;
        }
        tx.commit()?;
        Ok(())
    }
    pub fn playlist(&self,name:&str)->Result<Playlist>{
        let mut stmt=self.0.prepare("SELECT track FROM entries WHERE name=? ORDER BY pos")?;
        let tracks=stmt.query_map([name],|r|r.get(0))?.collect::<rusqlite::Result<_>>()?;
        Ok(Playlist{name:name.into(),tracks})
    }
    pub fn resolve(&self,s:&Song)->Result<MatchResult>{
        let title=normalize(&s.title);
        let artist=normalize(&s.artist);
        let mut stmt=self.0.prepare("SELECT id,isrc=?1 AS exact FROM tracks
            WHERE isrc=?1 OR (title=?2 AND artist=?3 AND title<>'' AND artist<>''
            AND (?4 IS NULL OR abs(ms-?4)<=2000))
            ORDER BY coalesce(isrc=?1,0) DESC LIMIT 2")?;
        let hits=stmt.query_map(params![code(s),title,artist,s.duration_ms],
            |r| Ok((r.get::<_,i64>(0)?,r.get::<_,Option<bool>>(1)?.unwrap_or_default())))?
            .collect::<rusqlite::Result<Vec<_>>>()?;
        Ok(match hits.as_slice(){
            []=>MatchResult::Missing,
            [(_,a),(_,b)] if a==b=>MatchResult::Ambiguous,
            [(id,true),..]=>MatchResult::Isrc(*id),
            [(id,false),..]=>MatchResult::Metadata(*id),
        })
    }
}
#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn snapshot_preserves_library_and_rejects_bad_records() -> Result<()> {
        let path = std::env::temp_dir().join(format!("openfy-{}.db", std::process::id()));
        let file = path.to_str().ok_or(Error::Schema)?;
        let mut db = Library::open(":memory:")?;
        let track = Track { path: "audio/song.flac".into(), gain_db: Some(-3.5), ..Default::default() };
        let id = db.upsert(&track)?;
        db.0.execute("UPDATE tracks SET data=json_set(data,'$.added_at',123)", [])?;
        db.upsert(&track)?;
        db.favorite(id, true)?;
        db.save(&Playlist { name: "mix".into(), tracks: vec![id, id] })?;
        db.snapshot(file)?;
        db.favorite(id, false)?;
        db.restore(file)?;
        let records = db.search_with_favorites("")?;
        assert_eq!(records[0].0, id);
        assert_eq!(records[0].1.added_at, Some(123));
        assert_eq!(records[0].1.gain_db, Some(-3.5));
        assert!(records[0].2);
        assert_eq!(db.playlist("mix")?.tracks, vec![id, id]);
        Connection::open(file)?.execute("UPDATE tracks SET data='invalid'", [])?;
        let result = db.restore(file);
        std::fs::remove_file(path)?;
        assert!(result.is_err());
        assert_eq!(db.playlist("mix")?.tracks, vec![id, id]);
        Ok(())
    }

    #[test]
    fn legacy_track_without_sample_rate() -> Result<()> {
        let mut record = serde_json::to_value(Track::default())?;
        if let Some(fields) = record.as_object_mut() {
            fields.remove("sample_rate");
        }
        let track: Track = serde_json::from_value(record)?;
        assert_eq!(track.sample_rate, None);
        Ok(())
    }

    #[test]
    fn accents(){assert_eq!(normalize(" Ca-Fé! "), "cafe");}
    #[test]
    fn library()->Result<()>{
        let mut db=Library::open(":memory:")?;
        let mut t=Track{path:"a".into(),song:Song{title:"Café".into(),artist:"A".into(),duration_ms:Some(3000),isrc:Some("ABC".into())},..Default::default()};
        let id=db.upsert(&t)?;
        assert_eq!(db.upsert(&t)?,id);
        assert_eq!(db.search("cafe")?.len(),1);
        t.song.title="other".into();
        assert_eq!(db.resolve(&t.song)?,MatchResult::Isrc(id));
        t.song.title="cafe".into();
        t.song.isrc=None;
        t.song.duration_ms=Some(5000);
        assert_eq!(db.resolve(&t.song)?,MatchResult::Metadata(id));
        t.song.duration_ms=Some(5001);
        assert_eq!(db.resolve(&t.song)?,MatchResult::Missing);
        db.save(&Playlist{name:"p".into(),tracks:vec![id]})?;
        assert_eq!(db.playlist("p")?.tracks,vec![id]);
        Ok(())
    }
}
