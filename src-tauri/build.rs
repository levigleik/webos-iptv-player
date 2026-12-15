fn main() {
    let app = tauri_build::AppManifest::new().commands(&[
        "prototype_open",
        "prototype_control",
        "prototype_shutdown",
    ]);
    tauri_build::try_build(tauri_build::Attributes::new().app_manifest(app))
        .expect("failed to build the desktop app manifest");
}
