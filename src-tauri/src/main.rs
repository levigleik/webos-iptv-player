#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use tauri::{webview::NewWindowResponse, Url, WebviewWindowBuilder};

mod local_playlists;
#[cfg(any(windows, target_os = "linux"))]
mod native_playback;
mod transport;

fn allowed_origin(url: &Url, allowed: &Url) -> bool {
    url.scheme() == allowed.scheme()
        && url.host() == allowed.host()
        && url.port_or_known_default() == allowed.port_or_known_default()
        && url.username().is_empty()
        && url.password().is_none()
}

fn origin_header(url: &Url) -> String {
    match (url.scheme(), url.host_str(), url.port()) {
        (scheme, Some(host), Some(port)) => format!("{scheme}://{host}:{port}"),
        (scheme, Some(host), None) => format!("{scheme}://{host}"),
        _ => "https://tauri.localhost".into(),
    }
}

// useHttpsScheme only applies on Windows and Android; WebKitGTK and
// WKWebView serve the bundled frontend from tauri://localhost.
fn packaged_origin() -> &'static str {
    if cfg!(any(windows, target_os = "android")) {
        "https://tauri.localhost"
    } else {
        "tauri://localhost"
    }
}

fn main() {
    let builder = tauri::Builder::default();
    #[cfg(any(windows, target_os = "linux"))]
    let builder = builder.invoke_handler(tauri::generate_handler![
        native_playback::prototype_open,
        native_playback::prototype_control,
        native_playback::prototype_shutdown,
        native_playback::media_open,
        native_playback::media_control,
        native_playback::media_set_layout,
        native_playback::media_shutdown,
        transport::transport_config,
        transport::transport_allow_origins,
        local_playlists::local_playlist_pick,
        local_playlists::local_playlist_delete,
    ]);
    #[cfg(not(any(windows, target_os = "linux")))]
    let builder = builder.invoke_handler(tauri::generate_handler![
        transport::transport_config,
        transport::transport_allow_origins,
        local_playlists::local_playlist_pick,
        local_playlists::local_playlist_delete,
    ]);
    builder
        .setup(|app| {
            let config = app.config();
            let window = &config.app.windows[0];
            let allowed = if !cfg!(dev) {
                Url::parse(packaged_origin())?
            } else {
                config
                    .build
                    .dev_url
                    .clone()
                    .ok_or("missing desktop dev URL")?
            };
            let app_origin = origin_header(&allowed);
            WebviewWindowBuilder::from_config(app, window)?
                .on_navigation(move |url| allowed_origin(url, &allowed))
                .on_new_window(|_, _| NewWindowResponse::Deny)
                .build()?;
            transport::install(app, app_origin)?;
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
    fn packaged_origin_matches_the_webview_scheme() {
        let expected = if cfg!(windows) {
            "https://tauri.localhost/index.html"
        } else {
            "tauri://localhost/index.html"
        };
        let allowed = Url::parse(packaged_origin()).unwrap();
        assert!(allowed_origin(&Url::parse(expected).unwrap(), &allowed));
    }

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
