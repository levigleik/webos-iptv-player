use serde::Serialize;
use std::{
    fs,
    path::{Path, PathBuf},
};
use tauri::{AppHandle, Manager};

pub(crate) const MAX_LOCAL_PLAYLIST_BYTES: u64 = 64 * 1024 * 1024;

#[derive(Clone, Debug, Serialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub(crate) struct ImportedPlaylist {
    pub(crate) id: String,
    pub(crate) name: String,
    pub(crate) url: String,
}

pub(crate) fn playlists_dir(app: &AppHandle) -> Result<PathBuf, &'static str> {
    let base = app
        .path()
        .app_local_data_dir()
        .map_err(|_| "local-playlist-dir")?;
    Ok(base.join("playlists"))
}

pub(crate) fn valid_playlist_id(id: &str) -> bool {
    id.len() == 32 && id.bytes().all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f'))
}

pub(crate) fn resolve_playlist_path(dir: &Path, id: &str) -> Result<PathBuf, &'static str> {
    if !valid_playlist_id(id) {
        return Err("invalid-playlist-id");
    }
    Ok(dir.join(format!("{id}.m3u")))
}

fn generate_id() -> Result<String, &'static str> {
    let mut bytes = [0u8; 16];
    getrandom::fill(&mut bytes).map_err(|_| "playlist-id-rng")?;
    let mut hex = String::with_capacity(32);
    for byte in bytes {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{byte:02x}");
    }
    Ok(hex)
}

pub(crate) fn import_playlist_file(
    dir: &Path,
    source: &Path,
) -> Result<ImportedPlaylist, &'static str> {
    let metadata = fs::metadata(source).map_err(|_| "local-playlist-read")?;
    if !metadata.is_file() {
        return Err("local-playlist-read");
    }
    if metadata.len() > MAX_LOCAL_PLAYLIST_BYTES {
        return Err("local-playlist-too-large");
    }
    fs::create_dir_all(dir).map_err(|_| "local-playlist-write")?;
    let id = generate_id()?;
    let dest = resolve_playlist_path(dir, &id)?;
    fs::copy(source, &dest).map_err(|_| "local-playlist-write")?;
    let name = source
        .file_stem()
        .and_then(|s| s.to_str())
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .unwrap_or("Local Playlist")
        .to_owned();
    Ok(ImportedPlaylist {
        url: format!("local-playlist://{id}"),
        id,
        name,
    })
}

pub(crate) fn delete_playlist_file(dir: &Path, id: &str) -> Result<(), &'static str> {
    let path = resolve_playlist_path(dir, id)?;
    match fs::remove_file(path) {
        Ok(()) => Ok(()),
        Err(err) if err.kind() == std::io::ErrorKind::NotFound => Ok(()),
        Err(_) => Err("local-playlist-delete"),
    }
}

#[cfg(windows)]
fn pick_m3u_file_dialog() -> Option<PathBuf> {
    use std::{ffi::OsString, os::windows::ffi::OsStringExt, ptr};
    use windows_sys::Win32::UI::Controls::Dialogs::{
        GetOpenFileNameW, OFN_FILEMUSTEXIST, OFN_NOCHANGEDIR, OFN_PATHMUSTEXIST, OPENFILENAMEW,
    };

    let mut filter: Vec<u16> =
        "M3U Playlists (*.m3u;*.m3u8)\0*.m3u;*.m3u8\0All Files (*.*)\0*.*\0\0"
            .encode_utf16()
            .collect();
    let mut buffer = vec![0u16; 32_768];
    let mut ofn: OPENFILENAMEW = unsafe { std::mem::zeroed() };
    ofn.lStructSize = std::mem::size_of::<OPENFILENAMEW>() as u32;
    ofn.hwndOwner = ptr::null_mut();
    ofn.lpstrFilter = filter.as_mut_ptr();
    ofn.lpstrFile = buffer.as_mut_ptr();
    ofn.nMaxFile = buffer.len() as u32;
    ofn.Flags = OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST | OFN_NOCHANGEDIR;

    let ok = unsafe { GetOpenFileNameW(&mut ofn) };
    if ok == 0 {
        return None;
    }
    let len = buffer.iter().position(|&c| c == 0).unwrap_or(buffer.len());
    if len == 0 {
        return None;
    }
    Some(PathBuf::from(OsString::from_wide(&buffer[..len])))
}

#[cfg(not(windows))]
fn pick_m3u_file_dialog() -> Option<PathBuf> {
    None
}

#[tauri::command]
pub(crate) async fn local_playlist_pick(
    app: AppHandle,
) -> Result<Option<ImportedPlaylist>, &'static str> {
    let dir = playlists_dir(&app)?;
    tauri::async_runtime::spawn_blocking(move || {
        let Some(selected) = pick_m3u_file_dialog() else {
            return Ok(None);
        };
        import_playlist_file(&dir, &selected).map(Some)
    })
    .await
    .map_err(|_| "local-playlist-dialog")?
}

#[tauri::command]
pub(crate) fn local_playlist_delete(app: AppHandle, id: String) -> Result<(), &'static str> {
    let dir = playlists_dir(&app)?;
    delete_playlist_file(&dir, &id)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn imports_reads_survives_source_move_and_deletes_copy() {
        let base =
            std::env::temp_dir().join(format!("iptv-local-pl-test-{}", generate_id().unwrap()));
        let src = base.join("source.m3u");
        let store = base.join("store");
        fs::create_dir_all(&base).unwrap();
        fs::write(&src, "#EXTM3U\n#EXTINF:-1,Alpha\nhttp://host/a\n").unwrap();

        let imported = import_playlist_file(&store, &src).unwrap();
        assert_eq!(imported.name, "source");
        assert!(valid_playlist_id(&imported.id));
        assert_eq!(imported.url, format!("local-playlist://{}", imported.id));

        // Removing the original file does not affect the app-owned copy.
        fs::remove_file(&src).unwrap();
        let stored_path = resolve_playlist_path(&store, &imported.id).unwrap();
        let text = fs::read_to_string(&stored_path).unwrap();
        assert!(text.contains("Alpha"));

        delete_playlist_file(&store, &imported.id).unwrap();
        assert!(!stored_path.exists());
        let _ = fs::remove_dir_all(&base);
    }

    #[test]
    fn rejects_invalid_or_traversal_playlist_ids() {
        let dir = Path::new("unused");
        assert_eq!(
            resolve_playlist_path(dir, "../secret"),
            Err("invalid-playlist-id")
        );
        assert_eq!(
            resolve_playlist_path(dir, "ABCDEF0123456789ABCDEF0123456789"),
            Err("invalid-playlist-id")
        );
        assert_eq!(
            resolve_playlist_path(dir, "short"),
            Err("invalid-playlist-id")
        );
    }
}
