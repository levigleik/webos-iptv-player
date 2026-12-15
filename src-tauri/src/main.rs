#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use tauri::{webview::NewWindowResponse, Url, WebviewWindowBuilder};

#[cfg(any(windows, target_os = "linux"))]
mod native_playback;

fn allowed_origin(url: &Url, allowed: &Url) -> bool {
    url.scheme() == allowed.scheme()
        && url.host() == allowed.host()
        && url.port_or_known_default() == allowed.port_or_known_default()
        && url.username().is_empty()
        && url.password().is_none()
}

fn main() {
    let builder = tauri::Builder::default();
    #[cfg(any(windows, target_os = "linux"))]
    let builder = builder.invoke_handler(tauri::generate_handler![
        native_playback::prototype_open,
        native_playback::prototype_control,
        native_playback::prototype_shutdown,
    ]);
    builder
        .setup(|app| {
            let config = app.config();
            let window = &config.app.windows[0];
            let allowed = if cfg!(feature = "custom-protocol") {
                Url::parse("https://tauri.localhost")?
            } else {
                config
                    .build
                    .dev_url
                    .clone()
                    .ok_or("missing desktop dev URL")?
            };
            let window_builder = WebviewWindowBuilder::from_config(app, window)?
                .on_navigation(move |url| allowed_origin(url, &allowed))
                .on_new_window(|_, _| NewWindowResponse::Deny);
            #[cfg(windows)]
            let window_builder = if native_playback::use_separate_surface() {
                window_builder.transparent(true)
            } else {
                window_builder
            };
            window_builder.build()?;
            #[cfg(any(windows, target_os = "linux"))]
            native_playback::install(app)?;
            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("failed to run the desktop app");
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn navigation_stays_inside_the_selected_origin() {
        let allowed = Url::parse("https://tauri.localhost").unwrap();
        for (url, expected) in [
            ("https://tauri.localhost/index.html", true),
            ("http://tauri.localhost/", false),
            ("https://tauri.localhost:1420/", false),
            ("https://tauri.localhost.host/", false),
            ("https://test@tauri.localhost/", false),
        ] {
            assert_eq!(
                allowed_origin(&Url::parse(url).unwrap(), &allowed),
                expected
            );
        }
    }
}
