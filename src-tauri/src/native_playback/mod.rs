mod mpv;
#[cfg(windows)]
mod separate_surface;
#[cfg(windows)]
mod surface;

use serde::{Deserialize, Serialize};
use std::{
    path::{Path, PathBuf},
    sync::{
        atomic::{AtomicBool, Ordering},
        mpsc::{self, Receiver, SyncSender},
        Arc, Mutex,
    },
    thread::{self, JoinHandle},
    time::{Duration, Instant},
};
use tauri::{App, AppHandle, Emitter, Manager, WindowEvent};
#[cfg(windows)]
use windows_sys::Win32::Foundation::HWND;

use self::mpv::{Api, Event, Player};

#[cfg(windows)]
pub(crate) fn use_separate_surface() -> bool {
    matches!(
        std::env::var("IPTV_TAURI_SEPARATE_SURFACE").as_deref(),
        Ok("1" | "true")
    )
}

const TICK: Duration = Duration::from_millis(20);
const POSITION_INTERVAL: Duration = Duration::from_millis(250);
const STATE_EVENT: &str = "prototype-media-state";

#[derive(Clone, Copy, Deserialize)]
#[serde(rename_all = "camelCase")]
pub(crate) enum Fixture {
    Mp4,
    Hls,
    Ts,
    DisconnectTs,
    Dash,
    #[serde(rename = "h264-30")]
    H264_30,
    #[serde(rename = "h264-60")]
    H264_60,
    #[serde(rename = "hevc-30")]
    Hevc30,
    #[serde(rename = "hevc-60")]
    Hevc60,
    #[serde(rename = "hevc10-30")]
    Hevc10_30,
    #[serde(rename = "hevc10-60")]
    Hevc10_60,
}

impl Fixture {
    fn resolve(self, root: &Path) -> Result<String, &'static str> {
        let file = match self {
            Self::Mp4 => return Ok("http://127.0.0.1:38380/direct.mp4".into()),
            Self::Hls => return Ok("http://127.0.0.1:38380/hls.m3u8".into()),
            Self::Ts => return Ok("http://127.0.0.1:38380/stream.ts".into()),
            Self::DisconnectTs => return Ok("http://127.0.0.1:38380/disconnect.ts".into()),
            Self::Dash => return Ok("http://127.0.0.1:38380/dash.mpd".into()),
            Self::H264_30 => "h264-30.mp4",
            Self::H264_60 => "h264-60.mp4",
            Self::Hevc30 => "hevc-30.mp4",
            Self::Hevc60 => "hevc-60.mp4",
            Self::Hevc10_30 => "hevc10-30.mp4",
            Self::Hevc10_60 => "hevc10-60.mp4",
        };
        let file = root
            .join(file)
            .canonicalize()
            .map_err(|_| "fixture-missing")?;
        if !file.starts_with(root) || !file.is_file() {
            return Err("fixture-path");
        }
        Ok(file.to_str().ok_or("fixture-path")?.into())
    }
}

#[derive(Deserialize)]
#[serde(tag = "type", rename_all = "camelCase")]
pub(crate) enum Control {
    Stop,
    Pause { value: bool },
    Seek { value: f64 },
    Volume { value: f64 },
    Aspect { value: Aspect },
    Audio { value: Option<u32> },
    Subtitle { value: Option<u32> },
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub(crate) enum Aspect {
    Original,
    Wide,
    Standard,
}

impl Control {
    fn valid(&self) -> bool {
        match self {
            Self::Seek { value } => (0.0..=7.0 * 86400.0).contains(value),
            Self::Volume { value } => (0.0..=100.0).contains(value),
            _ => true,
        }
    }

    fn apply(self, player: &Player<'_>) -> Result<(), &'static str> {
        fn track(value: Option<u32>) -> String {
            value
                .map(|id| id.to_string())
                .unwrap_or_else(|| "no".into())
        }
        match self {
            Self::Stop => Ok(()),
            Self::Pause { value } => player.set("pause", if value { "yes" } else { "no" }),
            Self::Seek { value } => player.command(&["seek", &value.to_string(), "absolute+exact"]),
            Self::Volume { value } => player.set("volume", &value.to_string()),
            Self::Aspect { value } => player.set(
                "video-aspect-override",
                match value {
                    Aspect::Original => "no",
                    Aspect::Wide => "16:9",
                    Aspect::Standard => "4:3",
                },
            ),
            Self::Audio { value } => player.set("aid", &track(value)),
            Self::Subtitle { value } => player.set("sid", &track(value)),
        }
    }
}

enum Request {
    Open {
        source: Fixture,
        load_id: u32,
        hardware: bool,
    },
    Control {
        load_id: u32,
        action: Control,
    },
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct Status {
    load_id: u32,
    state: &'static str,
    error: Option<&'static str>,
    position: Option<f64>,
    duration: Option<f64>,
    hardware_decoder: Option<String>,
    presentation_drops: Option<u64>,
    decoder_drops: Option<u64>,
    av_offset: Option<f64>,
    tracks: Vec<Track>,
}

#[derive(Clone, Serialize)]
struct Track {
    id: u32,
    kind: &'static str,
    selected: bool,
}

impl Status {
    fn new(load_id: u32, state: &'static str, error: Option<&'static str>) -> Self {
        Self {
            load_id,
            state,
            error,
            position: None,
            duration: None,
            hardware_decoder: None,
            presentation_drops: None,
            decoder_drops: None,
            av_offset: None,
            tracks: vec![],
        }
    }

    fn snapshot(load_id: u32, player: &Player<'_>) -> Self {
        let state = if player.get("paused-for-cache").as_deref() == Some("yes") {
            "buffering"
        } else if player.get("pause").as_deref() == Some("yes") {
            "paused"
        } else {
            "playing"
        };
        fn finite(player: &Player<'_>, key: &str) -> Option<f64> {
            player
                .get(key)?
                .parse::<f64>()
                .ok()
                .filter(|value| value.is_finite())
        }
        let mut status = Self::new(load_id, state, None);
        status.position = finite(player, "time-pos");
        status.duration = finite(player, "duration");
        status.av_offset = finite(player, "avsync");
        status.hardware_decoder = player.get("hwdec-current");
        status.presentation_drops = player
            .get("frame-drop-count")
            .and_then(|value| value.parse().ok());
        status.decoder_drops = player
            .get("decoder-frame-drop-count")
            .and_then(|value| value.parse().ok());
        status.tracks = (0..player
            .get("track-list/count")
            .and_then(|value| value.parse::<u32>().ok())
            .unwrap_or(0)
            .min(128))
            .filter_map(|index| {
                let key = format!("track-list/{index}");
                let kind = match player.get(&format!("{key}/type")).as_deref() {
                    Some("audio") => "audio",
                    Some("sub") => "subtitle",
                    _ => return None,
                };
                let id = player.get(&format!("{key}/id"))?.parse().ok()?;
                let selected = player.get(&format!("{key}/selected")).as_deref() == Some("yes");
                Some(Track { id, kind, selected })
            })
            .collect();
        status
    }
}

fn publish(app: &AppHandle, status: Status) {
    let _ = app.emit_to("main", STATE_EVENT, status);
}

pub(crate) struct Prototype {
    sender: SyncSender<Request>,
    closing: Arc<AtomicBool>,
    worker: Arc<Mutex<Option<JoinHandle<()>>>>,
    last_load_id: Mutex<u32>,
    #[cfg(windows)]
    separate: Option<Arc<separate_surface::SeparateSurface>>,
}

impl Prototype {
    fn open(&self, source: Fixture, hardware: bool) -> Result<u32, &'static str> {
        let mut last = self
            .last_load_id
            .lock()
            .map_err(|_| "prototype-unavailable")?;
        let load_id = last.checked_add(1).ok_or("prototype-load-limit")?;
        self.submit(Request::Open {
            source,
            load_id,
            hardware,
        })?;
        *last = load_id;
        Ok(load_id)
    }

    fn submit(&self, request: Request) -> Result<(), &'static str> {
        if self.closing.load(Ordering::Acquire) {
            return Err("prototype-closing");
        }
        self.sender.try_send(request).map_err(|error| match error {
            mpsc::TrySendError::Full(_) => "prototype-busy",
            mpsc::TrySendError::Disconnected(_) => "prototype-unavailable",
        })
    }
}

pub(crate) fn install(app: &App) -> Result<(), Box<dyn std::error::Error>> {
    let Some(root) = std::env::var_os("IPTV_TAURI_FIXTURE_DIR") else {
        return Ok(());
    };
    let root = PathBuf::from(root).canonicalize()?;
    if !root.is_dir() {
        return Err("prototype fixture path must be a directory".into());
    }
    let window = app
        .get_webview_window("main")
        .ok_or("missing main window")?;
    #[cfg(windows)]
    let parent = window.hwnd()?.0;
    #[cfg(windows)]
    let (wid, separate) = if use_separate_surface() {
        let separate = Arc::new(separate_surface::SeparateSurface::create()?);
        separate.align(parent);
        let wid = separate.handle();
        (wid, Some(separate))
    } else {
        (surface::create(parent)?, None)
    };
    #[cfg(target_os = "linux")]
    let wid: usize = 0;
    let (sender, receiver) = mpsc::sync_channel(16);
    let closing = Arc::new(AtomicBool::new(false));
    let worker_closing = closing.clone();
    let app_handle = app.handle().clone();
    #[cfg(windows)]
    let library = {
        let mut library = app.path().resource_dir()?.join("mpv").join("libmpv-2.dll");
        if cfg!(debug_assertions) && !library.is_file() {
            library = Path::new(env!("CARGO_MANIFEST_DIR")).join("resources/mpv/libmpv-2.dll");
        }
        library
    };
    #[cfg(target_os = "linux")]
    let library = PathBuf::new();
    let worker = thread::Builder::new()
        .name("libmpv-prototype".into())
        .spawn(move || {
            run(&app_handle, receiver, &worker_closing, wid, &library, &root);
        })?;
    #[cfg(windows)]
    {
        let parent = parent as usize;
        let event_closing = closing.clone();
        let event_separate = separate.clone();
        window.on_window_event(move |event| match event {
            WindowEvent::Resized(_) | WindowEvent::ScaleFactorChanged { .. } => {
                if let Some(surface) = event_separate.as_ref() {
                    surface.align(parent as HWND);
                } else {
                    surface::resize(parent, wid);
                }
            }
            WindowEvent::Moved(_) | WindowEvent::Focused(_) => {
                if let Some(surface) = event_separate.as_ref() {
                    surface.align(parent as HWND);
                }
            }
            WindowEvent::Destroyed => {
                event_closing.store(true, Ordering::Release);
            }
            _ => {}
        });
    }
    #[cfg(target_os = "linux")]
    {
        let event_closing = closing.clone();
        window.on_window_event(move |event| {
            if matches!(event, WindowEvent::Destroyed) {
                event_closing.store(true, Ordering::Release);
            }
        });
    }
    app.manage(Prototype {
        sender,
        closing,
        worker: Arc::new(Mutex::new(Some(worker))),
        last_load_id: Mutex::new(0),
        #[cfg(windows)]
        separate,
    });
    Ok(())
}

#[tauri::command]
pub(crate) fn prototype_open(
    app: AppHandle,
    source: Fixture,
    hardware: bool,
) -> Result<u32, &'static str> {
    app.try_state::<Prototype>()
        .ok_or("prototype-disabled")?
        .open(source, hardware)
}

#[tauri::command]
pub(crate) fn prototype_control(
    app: AppHandle,
    load_id: u32,
    action: Control,
) -> Result<(), &'static str> {
    if !action.valid() {
        return Err("invalid-control");
    }
    app.try_state::<Prototype>()
        .ok_or("prototype-disabled")?
        .submit(Request::Control { load_id, action })
}

#[tauri::command]
pub(crate) async fn prototype_shutdown(app: AppHandle) -> Result<(), &'static str> {
    let Some(prototype) = app.try_state::<Prototype>() else {
        return Ok(());
    };
    prototype.closing.store(true, Ordering::Release);
    let worker = prototype.worker.clone();
    tauri::async_runtime::spawn_blocking(move || {
        let mut worker = worker.lock().map_err(|_| "prototype-unavailable")?;
        if let Some(thread) = worker.take() {
            thread.join().map_err(|_| "prototype-unavailable")?;
        }
        Ok::<(), &'static str>(())
    })
    .await
    .map_err(|_| "prototype-unavailable")??;
    #[cfg(windows)]
    if let Some(surface) = prototype.separate.clone() {
        let _ = app.run_on_main_thread(move || surface.destroy());
    }
    Ok(())
}

fn run(
    app: &AppHandle,
    requests: Receiver<Request>,
    closing: &AtomicBool,
    surface: usize,
    library: &Path,
    fixtures: &Path,
) {
    let api = Api::load(library);
    let mut session = None;
    while !closing.load(Ordering::Acquire) {
        match requests.recv_timeout(TICK) {
            Ok(Request::Open {
                source,
                load_id,
                hardware,
            }) => {
                drop(session.take());
                publish(app, Status::new(load_id, "loading", None));
                let result = (|| {
                    let file = source.resolve(fixtures)?;
                    let player =
                        Player::new(api.as_ref().map_err(|error| *error)?, surface, hardware)?;
                    player.command(&["loadfile", &file])?;
                    Ok(player)
                })();
                match result {
                    Ok(player) => {
                        session = Some(Session {
                            load_id,
                            player,
                            ready: false,
                            last_update: Instant::now(),
                        })
                    }
                    Err(error) => publish(app, Status::new(load_id, "failed", Some(error))),
                }
            }
            Ok(Request::Control { load_id, action }) => {
                if let Some(active) = session.as_ref().filter(|active| active.load_id == load_id) {
                    if matches!(action, Control::Stop) {
                        drop(session.take());
                        publish(app, Status::new(load_id, "stopped", None));
                    } else if let Err(error) = action.apply(&active.player) {
                        publish(app, Status::new(load_id, "controlFailed", Some(error)));
                    }
                }
            }
            Err(mpsc::RecvTimeoutError::Disconnected) => break,
            Err(mpsc::RecvTimeoutError::Timeout) => {}
        }
        if session.as_mut().is_some_and(|active| active.poll(app)) {
            drop(session.take());
        }
    }
}

struct Session<'a> {
    load_id: u32,
    player: Player<'a>,
    ready: bool,
    last_update: Instant,
}

impl Session<'_> {
    fn poll(&mut self, app: &AppHandle) -> bool {
        for _ in 0..32 {
            match self.player.event() {
                Event::Ready => self.ready = true,
                Event::Ended => {
                    publish(app, Status::new(self.load_id, "ended", None));
                    return true;
                }
                Event::Failed => {
                    publish(
                        app,
                        Status::new(self.load_id, "failed", Some("player-playback")),
                    );
                    return true;
                }
                Event::Other => {}
                Event::None => break,
            }
        }
        if self.ready && self.last_update.elapsed() >= POSITION_INTERVAL {
            self.last_update = Instant::now();
            publish(app, Status::snapshot(self.load_id, &self.player));
        }
        false
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn allocates_load_ids_across_frontend_reloads_and_retries() {
        let (sender, receiver) = mpsc::sync_channel(1);
        let prototype = Prototype {
            sender,
            closing: Arc::new(AtomicBool::new(false)),
            worker: Arc::new(Mutex::new(None)),
            last_load_id: Mutex::new(0),
            #[cfg(windows)]
            separate: None,
        };
        assert_eq!(prototype.open(Fixture::Mp4, true), Ok(1));
        assert_eq!(prototype.open(Fixture::Hls, true), Err("prototype-busy"));
        assert!(matches!(
            receiver.recv(),
            Ok(Request::Open { load_id: 1, .. })
        ));
        assert_eq!(prototype.open(Fixture::Hls, true), Ok(2));
        assert!(matches!(
            receiver.recv(),
            Ok(Request::Open { load_id: 2, .. })
        ));
    }

    #[test]
    fn rejects_nonfinite_and_out_of_range_controls() {
        assert!(Control::Volume { value: 100.0 }.valid());
        assert!(!Control::Volume { value: 100.1 }.valid());
        assert!(!Control::Seek {
            value: f64::INFINITY
        }
        .valid());
        assert!(!Control::Seek { value: -1.0 }.valid());
    }

    #[test]
    fn fixture_urls_stay_on_the_expected_loopback_server() {
        for fixture in [
            Fixture::Mp4,
            Fixture::Hls,
            Fixture::Ts,
            Fixture::DisconnectTs,
            Fixture::Dash,
        ] {
            let value = fixture.resolve(Path::new("unused")).unwrap();
            let url = tauri::Url::parse(&value).unwrap();
            assert_eq!(url.host_str(), Some("127.0.0.1"));
            assert_eq!(url.port(), Some(38380));
        }
    }

    #[test]
    #[ignore = "run after staging the pinned libmpv DLL"]
    fn loads_and_initializes_the_pinned_library() {
        let path = Path::new(env!("CARGO_MANIFEST_DIR")).join("resources/mpv/libmpv-2.dll");
        let api = Api::load(&path).unwrap();
        let player = Player::new(&api, 0, false).unwrap();
        assert_eq!(player.get("mpv-version").as_deref(), Some("mpv v0.42.0"));
    }
}
