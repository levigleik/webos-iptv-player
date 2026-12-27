fn main() {
    let app = tauri_build::AppManifest::new().commands(&[
        "prototype_open",
        "prototype_control",
        "prototype_shutdown",
        "media_open",
        "media_control",
        "media_set_layout",
        "media_shutdown",
        "transport_config",
        "transport_allow_origins",
        "local_playlist_pick",
        "local_playlist_delete",
    ]);
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(app))
        .expect("failed to build the desktop app manifest");
}
