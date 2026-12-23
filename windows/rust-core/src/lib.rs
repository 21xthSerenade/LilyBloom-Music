use std::ffi::OsStr;
use std::fs;
use std::path::{Path, PathBuf};

use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;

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
    let title = path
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

    Track {
        path,
        title,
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
        json.push_str("\",\"extension\":\"");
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
