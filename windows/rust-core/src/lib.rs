use std::ffi::OsStr;
use std::fs::{self, File};
use std::io::BufReader;
use std::path::{Path, PathBuf};
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

use jni::objects::{JClass, JString};
use jni::sys::{jboolean, jfloat, jlong, jstring};
use jni::JNIEnv;
use lofty::file::{AudioFile, TaggedFileExt};
use lofty::probe::Probe;
use lofty::tag::Accessor;
use rodio::{Decoder, OutputStream, OutputStreamBuilder, Sink};

pub const CORE_VERSION: &str = env!("CARGO_PKG_VERSION");
const MAX_TRACKS: usize = 20_000;
const AUDIO_EXTENSIONS: &[&str] = &[
    "aac", "aif", "aiff", "alac", "ape", "flac", "m4a", "mp3", "oga", "ogg", "opus", "wav",
    "wma",
];

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Track {
    pub path: PathBuf,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub duration_ms: u64,
    pub extension: String,
}

pub fn scan_library(root: &Path) -> Vec<Track> {
    let mut tracks = Vec::new();
    let mut pending = vec![root.to_path_buf()];

    while let Some(directory) = pending.pop() {
        let Ok(entries) = fs::read_dir(&directory) else {
            continue;
        };

        for entry in entries.flatten() {
            let path = entry.path();
            let Ok(file_type) = entry.file_type() else {
                continue;
            };

            if file_type.is_dir() {
                pending.push(path);
            } else if file_type.is_file() && is_audio_file(&path) {
                tracks.push(track_from_path(path));
                if tracks.len() >= MAX_TRACKS {
                    tracks.sort_by(|a, b| a.title.to_lowercase().cmp(&b.title.to_lowercase()));
                    return tracks;
                }
            }
        }
    }

    tracks.sort_by(|a, b| a.title.to_lowercase().cmp(&b.title.to_lowercase()));
    tracks
}

fn is_audio_file(path: &Path) -> bool {
    path.extension()
        .and_then(OsStr::to_str)
        .map(|extension| {
            AUDIO_EXTENSIONS
                .iter()
                .any(|candidate| extension.eq_ignore_ascii_case(candidate))
        })
        .unwrap_or(false)
}

fn track_from_path(path: PathBuf) -> Track {
    let fallback_title = path
        .file_stem()
        .and_then(OsStr::to_str)
        .filter(|value| !value.trim().is_empty())
        .unwrap_or("Unknown track")
        .to_owned();
    let extension = path
        .extension()
        .and_then(OsStr::to_str)
        .unwrap_or_default()
        .to_ascii_lowercase();

    let mut title = fallback_title;
    let mut artist = String::new();
    let mut album = String::new();
    let mut duration_ms = 0;

    if let Ok(tagged) = Probe::open(&path).and_then(|probe| probe.read()) {
        duration_ms = tagged.properties().duration().as_millis() as u64;
        if let Some(tag) = tagged.primary_tag().or_else(|| tagged.first_tag()) {
            if let Some(value) = tag.title() {
                if !value.trim().is_empty() {
                    title = value.into_owned();
                }
            }
            artist = tag.artist().map(|value| value.into_owned()).unwrap_or_default();
            album = tag.album().map(|value| value.into_owned()).unwrap_or_default();
        }
    }

    Track {
        path,
        title,
        artist,
        album,
        duration_ms,
        extension,
    }
}

pub fn tracks_to_json(tracks: &[Track]) -> String {
    let mut json = String::from("[");
    for (index, track) in tracks.iter().enumerate() {
        if index > 0 {
            json.push(',');
        }
        json.push_str("{\"path\":\"");
        json.push_str(&escape_json(&track.path.to_string_lossy()));
        json.push_str("\",\"title\":\"");
        json.push_str(&escape_json(&track.title));
        json.push_str("\",\"artist\":\"");
        json.push_str(&escape_json(&track.artist));
        json.push_str("\",\"album\":\"");
        json.push_str(&escape_json(&track.album));
        json.push_str("\",\"durationMs\":");
        json.push_str(&track.duration_ms.to_string());
        json.push_str(",\"extension\":\"");
        json.push_str(&escape_json(&track.extension));
        json.push_str("\"}");
    }
    json.push(']');
    json
}

fn escape_json(value: &str) -> String {
    let mut escaped = String::with_capacity(value.len());
    for character in value.chars() {
        match character {
            '"' => escaped.push_str("\\\""),
            '\\' => escaped.push_str("\\\\"),
            '\n' => escaped.push_str("\\n"),
            '\r' => escaped.push_str("\\r"),
            '\t' => escaped.push_str("\\t"),
            character if character.is_control() => {
                escaped.push_str(&format!("\\u{:04x}", character as u32));
            }
            character => escaped.push(character),
        }
    }
    escaped
}

struct Player {
    _stream: OutputStream,
    sink: Sink,
    path: String,
    duration_ms: u64,
}

fn player() -> &'static Mutex<Option<Player>> {
    static PLAYER: OnceLock<Mutex<Option<Player>>> = OnceLock::new();
    PLAYER.get_or_init(|| Mutex::new(None))
}

fn play_path(path: &str) -> bool {
    let Ok(file) = File::open(path) else {
        return false;
    };
    let Ok(source) = Decoder::new(BufReader::new(file)) else {
        return false;
    };
    let duration_ms = track_from_path(PathBuf::from(path)).duration_ms;

    let mut guard = match player().lock() {
        Ok(guard) => guard,
        Err(_) => return false,
    };

    if guard.is_none() {
        let Ok(stream) = OutputStreamBuilder::open_default_stream() else {
            return false;
        };
        let sink = Sink::connect_new(stream.mixer());
        *guard = Some(Player {
            _stream: stream,
            sink,
            path: String::new(),
            duration_ms: 0,
        });
    }

    let Some(current) = guard.as_mut() else {
        return false;
    };
    current.sink.stop();
    current.sink.append(source);
    current.sink.play();
    current.path = path.to_owned();
    current.duration_ms = duration_ms;
    true
}

fn player_state_json() -> String {
    let guard = match player().lock() {
        Ok(guard) => guard,
        Err(_) => return "{\"playing\":false,\"positionMs\":0,\"durationMs\":0,\"path\":\"\"}".into(),
    };
    let Some(current) = guard.as_ref() else {
        return "{\"playing\":false,\"positionMs\":0,\"durationMs\":0,\"path\":\"\"}".into();
    };
    format!(
        "{{\"playing\":{},\"positionMs\":{},\"durationMs\":{},\"path\":\"{}\"}}",
        !current.sink.is_paused() && !current.sink.empty(),
        current.sink.get_pos().as_millis(),
        current.duration_ms,
        escape_json(&current.path),
    )
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativePlay(
    mut env: JNIEnv,
    _class: JClass,
    path: JString,
) -> jboolean {
    let path: String = env.get_string(&path).map(Into::into).unwrap_or_default();
    if play_path(&path) { 1 } else { 0 }
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativePause(
    _env: JNIEnv,
    _class: JClass,
) {
    if let Ok(guard) = player().lock() {
        if let Some(current) = guard.as_ref() {
            current.sink.pause();
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativeResume(
    _env: JNIEnv,
    _class: JClass,
) {
    if let Ok(guard) = player().lock() {
        if let Some(current) = guard.as_ref() {
            current.sink.play();
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativeStop(
    _env: JNIEnv,
    _class: JClass,
) {
    if let Ok(guard) = player().lock() {
        if let Some(current) = guard.as_ref() {
            current.sink.stop();
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativeSeek(
    _env: JNIEnv,
    _class: JClass,
    position_ms: jlong,
) -> jboolean {
    let Ok(guard) = player().lock() else {
        return 0;
    };
    let Some(current) = guard.as_ref() else {
        return 0;
    };
    if current
        .sink
        .try_seek(Duration::from_millis(position_ms.max(0) as u64))
        .is_ok()
    {
        1
    } else {
        0
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativeSetVolume(
    _env: JNIEnv,
    _class: JClass,
    volume: jfloat,
) {
    if let Ok(guard) = player().lock() {
        if let Some(current) = guard.as_ref() {
            current.sink.set_volume(volume.clamp(0.0, 1.0));
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativePlayerState(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    env.new_string(player_state_json())
        .expect("failed to create player state string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativeVersion(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    env.new_string(CORE_VERSION)
        .expect("failed to create core version string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_lilybloom_music_windows_RustCore_nativeScanLibrary(
    mut env: JNIEnv,
    _class: JClass,
    root: JString,
) -> jstring {
    let root: String = env
        .get_string(&root)
        .map(Into::into)
        .unwrap_or_default();
    let tracks = scan_library(Path::new(&root));
    env.new_string(tracks_to_json(&tracks))
        .expect("failed to create library scan string")
        .into_raw()
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    #[test]
    fn scans_audio_files_recursively() {
        let unique = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .expect("system time")
            .as_nanos();
        let root = std::env::temp_dir().join(format!("lilybloom-core-{unique}"));
        let nested = root.join("album");
        fs::create_dir_all(&nested).expect("create test library");
        fs::write(nested.join("Bloom.flac"), []).expect("write flac");
        fs::write(root.join("cover.jpg"), []).expect("write cover");

        let tracks = scan_library(&root);

        assert_eq!(tracks.len(), 1);
        assert_eq!(tracks[0].title, "Bloom");
        assert_eq!(tracks[0].extension, "flac");
        fs::remove_dir_all(root).expect("remove test library");
    }

    #[test]
    fn escapes_json_strings() {
        assert_eq!(escape_json("a\"b\\c"), "a\\\"b\\\\c");
    }
}
