mod mpv;
#[cfg(windows)]
mod separate_surface;
#[cfg(windows)]
mod surface;

use serde::{Deserialize, Serialize};
use std::{
    collections::HashMap,
    fs,
    path::{Path, PathBuf},
    sync::{
        atomic::{AtomicBool, AtomicU64, Ordering},
        mpsc::{self, Receiver, SyncSender},
        Arc, Mutex,
    },
    thread::{self, JoinHandle},
    time::{Duration, Instant},
};
use tauri::{App, AppHandle, Emitter, Manager, Url, WindowEvent};
#[cfg(windows)]
use windows_sys::Win32::Foundation::HWND;

use self::mpv::{Api, Event, OpenConfig, Player};
#[cfg(windows)]
use self::separate_surface::{SeparateSurface, SurfaceRect};

#[cfg(not(windows))]
#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub(crate) struct SurfaceRect {
    pub(crate) x: i32,
    pub(crate) y: i32,
    pub(crate) width: i32,
    pub(crate) height: i32,
}

#[cfg(not(windows))]
impl SurfaceRect {
    pub(crate) fn valid(self) -> bool {
        self.width > 0 && self.height > 0 && self.width <= 16_384 && self.height <= 16_384
    }
}

const TICK: Duration = Duration::from_millis(20);
const POSITION_INTERVAL: Duration = Duration::from_millis(250);
const PROTOTYPE_STATE_EVENT: &str = "prototype-media-state";
const MEDIA_STATE_EVENT: &str = "media-state";
const MAX_URL_LEN: usize = 8_192;
const MAX_HEADERS: usize = 16;
const MAX_HEADER_VALUE_LEN: usize = 4_096;
const MAX_SUBTITLE_BYTES: usize = 5 * 1024 * 1024;
static TEMP_SUB_COUNTER: AtomicU64 = AtomicU64::new(1);

#[derive(Clone)]
enum SurfaceHost {
    #[cfg(windows)]
    Separate {
        overlay: usize,
        surface: Arc<SeparateSurface>,
    },
    #[cfg(windows)]
    Child { parent: usize, child: usize },
    #[cfg(not(windows))]
    Detached,
}

impl SurfaceHost {
    fn handle(&self) -> usize {
        match self {
            #[cfg(windows)]
            Self::Separate { surface, .. } => surface.handle(),
            #[cfg(windows)]
            Self::Child { child, .. } => *child,
            #[cfg(not(windows))]
            Self::Detached => 0,
        }
    }

    fn align(&self) {
        match self {
            #[cfg(windows)]
            Self::Separate { overlay, surface } => surface.align(*overlay as HWND),
            #[cfg(windows)]
            Self::Child { parent, child } => surface::resize(*parent, *child),
            #[cfg(not(windows))]
            Self::Detached => {}
        }
    }

    fn set_active(&self, app: &AppHandle, active: bool) {
        #[cfg(windows)]
        if let Self::Separate { overlay, surface } = self {
            let overlay = *overlay;
            let surface = surface.clone();
            let (tx, rx) = mpsc::sync_channel::<()>(1);
            if app
                .run_on_main_thread(move || {
                    surface.set_active(active);
                    if active {
                        surface.align(overlay as HWND);
                    }
                    let _ = tx.send(());
                })
                .is_ok()
            {
                let _ = rx.recv_timeout(Duration::from_millis(500));
            }
        }
        #[cfg(not(windows))]
        let _ = (app, active);
    }

    fn set_rect(&self, app: &AppHandle, rect: Option<SurfaceRect>) {
        #[cfg(windows)]
        if let Self::Separate { overlay, surface } = self {
            let overlay = *overlay;
            let surface = surface.clone();
            let _ = app.run_on_main_thread(move || {
                surface.set_rect(rect);
                surface.align(overlay as HWND);
            });
        }
        #[cfg(not(windows))]
        let _ = (app, rect);
    }

    fn destroy(&self) {
        #[cfg(windows)]
        if let Self::Separate { surface, .. } = self {
            surface.destroy();
        }
    }
}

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
    fn resolve(self, root: Option<&Path>) -> Result<String, &'static str> {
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
        let root = root.ok_or("prototype-disabled")?;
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

#[derive(Clone, Default, Deserialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct MediaOpenOptions {
    pub(crate) hardware: Option<bool>,
    pub(crate) start_seconds: Option<f64>,
    pub(crate) volume: Option<f64>,
    pub(crate) mute: Option<bool>,
    pub(crate) rate: Option<f64>,
}

#[derive(Deserialize)]
#[serde(tag = "type", rename_all = "camelCase")]
pub(crate) enum Control {
    Stop,
    Pause { value: bool },
    Seek { value: f64 },
    Volume { value: f64 },
    Mute { value: bool },
    Rate { value: f64 },
    Aspect { value: Aspect },
    Audio { value: Option<u32> },
    Subtitle { value: Option<u32> },
    SubtitleDelay { value: f64 },
    AddSubtitleUrl { url: String },
    AddSubtitleText { content: String, format: String },
}

#[derive(Deserialize)]
#[serde(rename_all = "camelCase")]
pub(crate) enum Aspect {
    Original,
    Wide,
    Standard,
    Zoom,
}

fn validate_http_url(raw: &str) -> Result<String, &'static str> {
    if raw.is_empty()
        || raw.len() > MAX_URL_LEN
        || raw.bytes().any(|b| b == 0 || b == b'\r' || b == b'\n')
    {
        return Err("invalid-url");
    }
    let parsed = Url::parse(raw).map_err(|_| "invalid-url")?;
    match parsed.scheme() {
        "http" | "https" => Ok(parsed.into()),
        _ => Err("invalid-url"),
    }
}

fn valid_header_name(name: &str) -> bool {
    !name.is_empty()
        && name.len() <= 128
        && name.bytes().all(|b| {
            matches!(
                b,
                b'!' | b'#' | b'$' | b'%' | b'&' | b'\'' | b'*' | b'+' | b'-' | b'.' | b'^'
                    | b'_' | b'`' | b'|' | b'~' | b'0'..=b'9' | b'a'..=b'z' | b'A'..=b'Z'
            )
        })
}

fn validate_headers(
    headers: Option<HashMap<String, String>>,
) -> Result<Vec<(String, String)>, &'static str> {
    let Some(headers) = headers else {
        return Ok(Vec::new());
    };
    if headers.len() > MAX_HEADERS {
        return Err("invalid-headers");
    }
    let mut validated = Vec::with_capacity(headers.len());
    for (name, value) in headers {
        if !valid_header_name(&name)
            || value.len() > MAX_HEADER_VALUE_LEN
            || value.bytes().any(|b| b == 0 || b == b'\r' || b == b'\n')
        {
            return Err("invalid-headers");
        }
        validated.push((name, value));
    }
    Ok(validated)
}

fn sanitize_sub_extension(format: &str) -> &'static str {
    match format.trim().to_ascii_lowercase().as_str() {
        "vtt" | "webvtt" => "vtt",
        "ass" => "ass",
        "ssa" => "ssa",
        _ => "srt",
    }
}

impl Control {
    fn valid(&self) -> bool {
        match self {
            Self::Seek { value } => value.is_finite() && (0.0..=7.0 * 86400.0).contains(value),
            Self::Volume { value } => value.is_finite() && (0.0..=100.0).contains(value),
            Self::Rate { value } => value.is_finite() && (0.25..=4.0).contains(value),
            Self::SubtitleDelay { value } => value.is_finite() && (-60.0..=60.0).contains(value),
            Self::AddSubtitleUrl { url } => validate_http_url(url).is_ok(),
            Self::AddSubtitleText { content, .. } => {
                !content.is_empty() && content.len() <= MAX_SUBTITLE_BYTES
            }
            _ => true,
        }
    }

    fn apply(self, player: &Player<'_>, temp_files: &mut Vec<PathBuf>) -> Result<(), &'static str> {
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
            Self::Mute { value } => player.set("mute", if value { "yes" } else { "no" }),
            Self::Rate { value } => player.set("speed", &value.to_string()),
            Self::Aspect { value } => match value {
                Aspect::Original => {
                    player.set("panscan", "0")?;
                    player.set("video-aspect-override", "no")
                }
                Aspect::Wide => {
                    player.set("panscan", "0")?;
                    player.set("video-aspect-override", "16:9")
                }
                Aspect::Standard => {
                    player.set("panscan", "0")?;
                    player.set("video-aspect-override", "4:3")
                }
                Aspect::Zoom => {
                    player.set("video-aspect-override", "no")?;
                    player.set("panscan", "1.0")
                }
            },
            Self::Audio { value } => player.set("aid", &track(value)),
            Self::Subtitle { value } => player.set("sid", &track(value)),
            Self::SubtitleDelay { value } => player.set("sub-delay", &format!("{value:.3}")),
            Self::AddSubtitleUrl { url } => {
                let target = validate_http_url(&url)?;
                player.command(&["sub-add", &target, "select"])
            }
            Self::AddSubtitleText { content, format } => {
                if content.is_empty() || content.len() > MAX_SUBTITLE_BYTES {
                    return Err("invalid-control");
                }
                let ext = sanitize_sub_extension(&format);
                let seq = TEMP_SUB_COUNTER.fetch_add(1, Ordering::Relaxed);
                let path = std::env::temp_dir()
                    .join(format!("iptv-sub-{}-{seq}.{ext}", std::process::id()));
                fs::write(&path, content.as_bytes()).map_err(|_| "subtitle-io")?;
                let target = path.to_str().ok_or("subtitle-io")?.to_owned();
                temp_files.push(path);
                player.command(&["sub-add", &target, "select"])
            }
        }
    }
}

#[derive(Clone, Copy)]
enum EventChannel {
    Prototype,
    Media,
}

impl EventChannel {
    fn name(self) -> &'static str {
        match self {
            Self::Prototype => PROTOTYPE_STATE_EVENT,
            Self::Media => MEDIA_STATE_EVENT,
        }
    }
}

enum OpenSource {
    Fixture(Fixture),
    Url(String),
}

enum Request {
    Open {
        source: OpenSource,
        load_id: u32,
        config: OpenConfig,
        channel: EventChannel,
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
    paused: bool,
    seeking: bool,
    position: Option<f64>,
    duration: Option<f64>,
    buffered_end: Option<f64>,
    video_width: Option<u32>,
    video_height: Option<u32>,
    hardware_decoder: Option<String>,
    presentation_drops: Option<u64>,
    decoder_drops: Option<u64>,
    av_offset: Option<f64>,
    tracks: Vec<Track>,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct Track {
    id: u32,
    kind: &'static str,
    selected: bool,
    title: Option<String>,
    lang: Option<String>,
    default: bool,
    forced: bool,
    codec: Option<String>,
}

impl Status {
    fn new(load_id: u32, state: &'static str, error: Option<&'static str>) -> Self {
        Self {
            load_id,
            state,
            error,
            paused: state == "paused",
            seeking: false,
            position: None,
            duration: None,
            buffered_end: None,
            video_width: None,
            video_height: None,
            hardware_decoder: None,
            presentation_drops: None,
            decoder_drops: None,
            av_offset: None,
            tracks: vec![],
        }
    }

    fn snapshot(load_id: u32, player: &Player<'_>) -> Self {
        let paused = player.get("pause").as_deref() == Some("yes");
        let seeking = player.get("seeking").as_deref() == Some("yes");
        let state = if player.get("paused-for-cache").as_deref() == Some("yes") {
            "buffering"
        } else if paused {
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
        status.paused = paused;
        status.seeking = seeking;
        status.position = finite(player, "time-pos");
        status.duration = finite(player, "duration");
        status.buffered_end = finite(player, "demuxer-cache-time");
        status.video_width = player
            .get("video-params/w")
            .and_then(|value| value.parse().ok());
        status.video_height = player
            .get("video-params/h")
            .and_then(|value| value.parse().ok());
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
                let title = player
                    .get(&format!("{key}/title"))
                    .filter(|s| !s.is_empty());
                let lang = player.get(&format!("{key}/lang")).filter(|s| !s.is_empty());
                let default = player.get(&format!("{key}/default")).as_deref() == Some("yes");
                let forced = player.get(&format!("{key}/forced")).as_deref() == Some("yes");
                let codec = player
                    .get(&format!("{key}/codec"))
                    .filter(|s| !s.is_empty());
                Some(Track {
                    id,
                    kind,
                    selected,
                    title,
                    lang,
                    default,
                    forced,
                    codec,
                })
            })
            .collect();
        status
    }
}

fn publish(app: &AppHandle, channel: EventChannel, status: Status) {
    let _ = app.emit_to("main", channel.name(), status);
}

pub(crate) struct NativePlayback {
    sender: SyncSender<Request>,
    closing: Arc<AtomicBool>,
    worker: Arc<Mutex<Option<JoinHandle<()>>>>,
    last_load_id: Mutex<u32>,
    surface: SurfaceHost,
    fixtures_enabled: bool,
}

impl NativePlayback {
    fn open(
        &self,
        source: OpenSource,
        config: OpenConfig,
        channel: EventChannel,
    ) -> Result<u32, &'static str> {
        let mut last = self
            .last_load_id
            .lock()
            .map_err(|_| "prototype-unavailable")?;
        let load_id = last.checked_add(1).ok_or("prototype-load-limit")?;
        self.submit(Request::Open {
            source,
            load_id,
            config,
            channel,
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
    let fixture_root = match std::env::var_os("IPTV_TAURI_FIXTURE_DIR") {
        Some(path) => {
            let canonical = PathBuf::from(path).canonicalize()?;
            if !canonical.is_dir() {
                return Err("prototype fixture path must be a directory".into());
            }
            Some(canonical)
        }
        None => None,
    };
    let fixtures_enabled = fixture_root.is_some();
    let window = app
        .get_webview_window("main")
        .ok_or("missing main window")?;
    #[cfg(windows)]
    let surface = {
        let parent = window.hwnd()?.0;
        let use_child = std::env::var("IPTV_TAURI_SURFACE_MODE")
            .map(|value| value.eq_ignore_ascii_case("child"))
            .unwrap_or(false);
        if use_child {
            let child = surface::create(parent)?;
            SurfaceHost::Child {
                parent: parent as usize,
                child,
            }
        } else {
            SurfaceHost::Separate {
                overlay: parent as usize,
                surface: Arc::new(SeparateSurface::create()?),
            }
        }
    };
    #[cfg(not(windows))]
    let surface = SurfaceHost::Detached;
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
    let worker_surface = surface.clone();
    let worker = thread::Builder::new()
        .name("libmpv-playback".into())
        .spawn(move || {
            run(
                &app_handle,
                receiver,
                &worker_closing,
                &worker_surface,
                &library,
                fixture_root.as_deref(),
            );
        })?;
    let event_closing = closing.clone();
    let event_surface = surface.clone();
    window.on_window_event(move |event| match event {
        WindowEvent::Resized(_)
        | WindowEvent::Moved(_)
        | WindowEvent::ScaleFactorChanged { .. }
        | WindowEvent::Focused(true) => event_surface.align(),
        WindowEvent::Destroyed => {
            event_closing.store(true, Ordering::Release);
            event_surface.destroy();
        }
        _ => {}
    });
    app.manage(NativePlayback {
        sender,
        closing,
        worker: Arc::new(Mutex::new(Some(worker))),
        last_load_id: Mutex::new(0),
        surface,
        fixtures_enabled,
    });
    Ok(())
}

#[tauri::command]
pub(crate) fn prototype_open(
    app: AppHandle,
    source: Fixture,
    hardware: bool,
) -> Result<u32, &'static str> {
    let playback = app
        .try_state::<NativePlayback>()
        .ok_or("prototype-disabled")?;
    if !playback.fixtures_enabled {
        return Err("prototype-disabled");
    }
    playback.open(
        OpenSource::Fixture(source),
        OpenConfig {
            hardware,
            ..OpenConfig::default()
        },
        EventChannel::Prototype,
    )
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
    app.try_state::<NativePlayback>()
        .ok_or("prototype-disabled")?
        .submit(Request::Control { load_id, action })
}

#[tauri::command]
pub(crate) async fn prototype_shutdown(app: AppHandle) -> Result<(), &'static str> {
    media_shutdown(app).await
}

#[tauri::command]
pub(crate) fn media_open(
    app: AppHandle,
    url: String,
    headers: Option<HashMap<String, String>>,
    options: Option<MediaOpenOptions>,
) -> Result<u32, &'static str> {
    let validated_url = validate_http_url(&url)?;
    let validated_headers = validate_headers(headers)?;
    let opts = options.unwrap_or_default();
    if let Some(start) = opts.start_seconds {
        if !start.is_finite() || !(0.0..=7.0 * 86400.0).contains(&start) {
            return Err("invalid-options");
        }
    }
    if let Some(volume) = opts.volume {
        if !volume.is_finite() || !(0.0..=100.0).contains(&volume) {
            return Err("invalid-options");
        }
    }
    if let Some(rate) = opts.rate {
        if !rate.is_finite() || !(0.25..=4.0).contains(&rate) {
            return Err("invalid-options");
        }
    }
    let config = OpenConfig {
        hardware: opts.hardware.unwrap_or(true),
        start_seconds: opts.start_seconds,
        volume: opts.volume,
        mute: opts.mute,
        rate: opts.rate,
        headers: validated_headers,
    };
    app.try_state::<NativePlayback>()
        .ok_or("playback-unavailable")?
        .open(OpenSource::Url(validated_url), config, EventChannel::Media)
}

#[tauri::command]
pub(crate) fn media_control(
    app: AppHandle,
    load_id: u32,
    action: Control,
) -> Result<(), &'static str> {
    if !action.valid() {
        return Err("invalid-control");
    }
    app.try_state::<NativePlayback>()
        .ok_or("playback-unavailable")?
        .submit(Request::Control { load_id, action })
}

#[tauri::command]
pub(crate) fn media_set_layout(
    app: AppHandle,
    rect: Option<SurfaceRect>,
) -> Result<(), &'static str> {
    if let Some(r) = rect {
        if !r.valid() {
            return Err("invalid-layout");
        }
    }
    let playback = app
        .try_state::<NativePlayback>()
        .ok_or("playback-unavailable")?;
    playback.surface.set_rect(&app, rect);
    Ok(())
}

#[tauri::command]
pub(crate) async fn media_shutdown(app: AppHandle) -> Result<(), &'static str> {
    let Some(playback) = app.try_state::<NativePlayback>() else {
        return Ok(());
    };
    playback.closing.store(true, Ordering::Release);
    playback.surface.set_active(&app, false);
    let worker = playback.worker.clone();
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
    {
        let surface = playback.surface.clone();
        let _ = app.run_on_main_thread(move || surface.destroy());
    }
    Ok(())
}

fn run(
    app: &AppHandle,
    requests: Receiver<Request>,
    closing: &AtomicBool,
    surface: &SurfaceHost,
    library: &Path,
    fixtures: Option<&Path>,
) {
    let api = Api::load(library);
    let mut session: Option<Session<'_>> = None;
    let surface_handle = surface.handle();
    while !closing.load(Ordering::Acquire) {
        match requests.recv_timeout(TICK) {
            Ok(Request::Open {
                source,
                load_id,
                config,
                channel,
            }) => {
                drop(session.take());
                publish(app, channel, Status::new(load_id, "loading", None));
                surface.set_active(app, true);
                let result = (|| {
                    let target = match source {
                        OpenSource::Fixture(fixture) => fixture.resolve(fixtures)?,
                        OpenSource::Url(url) => url,
                    };
                    let player = Player::new(
                        api.as_ref().map_err(|error| *error)?,
                        surface_handle,
                        &config,
                    )?;
                    player.command(&["loadfile", &target])?;
                    Ok(player)
                })();
                match result {
                    Ok(player) => {
                        session = Some(Session {
                            load_id,
                            channel,
                            player,
                            ready: false,
                            last_update: Instant::now(),
                            temp_files: Vec::new(),
                        });
                    }
                    Err(error) => {
                        surface.set_active(app, false);
                        publish(app, channel, Status::new(load_id, "failed", Some(error)));
                    }
                }
            }
            Ok(Request::Control { load_id, action }) => {
                if let Some(active) = session.as_mut().filter(|active| active.load_id == load_id) {
                    let channel = active.channel;
                    if matches!(action, Control::Stop) {
                        drop(session.take());
                        surface.set_active(app, false);
                        publish(app, channel, Status::new(load_id, "stopped", None));
                    } else if let Err(error) = action.apply(&active.player, &mut active.temp_files)
                    {
                        publish(
                            app,
                            channel,
                            Status::new(load_id, "controlFailed", Some(error)),
                        );
                    }
                }
            }
            Err(mpsc::RecvTimeoutError::Disconnected) => break,
            Err(mpsc::RecvTimeoutError::Timeout) => {}
        }
        if session.as_mut().is_some_and(|active| active.poll(app)) {
            drop(session.take());
            surface.set_active(app, false);
        }
    }
    drop(session.take());
    surface.set_active(app, false);
}

struct Session<'a> {
    load_id: u32,
    channel: EventChannel,
    player: Player<'a>,
    ready: bool,
    last_update: Instant,
    temp_files: Vec<PathBuf>,
}

impl Drop for Session<'_> {
    fn drop(&mut self) {
        for path in &self.temp_files {
            let _ = fs::remove_file(path);
        }
    }
}

impl Session<'_> {
    fn poll(&mut self, app: &AppHandle) -> bool {
        for _ in 0..32 {
            match self.player.event() {
                Event::Ready => {
                    self.ready = true;
                    self.last_update = Instant::now();
                    publish(
                        app,
                        self.channel,
                        Status::snapshot(self.load_id, &self.player),
                    );
                }
                Event::Ended => {
                    publish(app, self.channel, Status::new(self.load_id, "ended", None));
                    return true;
                }
                Event::Failed => {
                    publish(
                        app,
                        self.channel,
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
            publish(
                app,
                self.channel,
                Status::snapshot(self.load_id, &self.player),
            );
        }
        false
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn test_playback(capacity: usize) -> (NativePlayback, Receiver<Request>) {
        let (sender, receiver) = mpsc::sync_channel(capacity);
        let playback = NativePlayback {
            sender,
            closing: Arc::new(AtomicBool::new(false)),
            worker: Arc::new(Mutex::new(None)),
            last_load_id: Mutex::new(0),
            #[cfg(windows)]
            surface: SurfaceHost::Child {
                parent: 0,
                child: 0,
            },
            #[cfg(not(windows))]
            surface: SurfaceHost::Detached,
            fixtures_enabled: true,
        };
        (playback, receiver)
    }

    #[test]
    fn allocates_load_ids_across_frontend_reloads_and_retries() {
        let (playback, receiver) = test_playback(1);
        assert_eq!(
            playback.open(
                OpenSource::Fixture(Fixture::Mp4),
                OpenConfig::default(),
                EventChannel::Prototype,
            ),
            Ok(1)
        );
        assert_eq!(
            playback.open(
                OpenSource::Fixture(Fixture::Hls),
                OpenConfig::default(),
                EventChannel::Prototype,
            ),
            Err("prototype-busy")
        );
        assert!(matches!(
            receiver.recv(),
            Ok(Request::Open { load_id: 1, .. })
        ));
        assert_eq!(
            playback.open(
                OpenSource::Fixture(Fixture::Hls),
                OpenConfig::default(),
                EventChannel::Prototype,
            ),
            Ok(2)
        );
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
        assert!(Control::Rate { value: 1.5 }.valid());
        assert!(!Control::Rate { value: 10.0 }.valid());
        assert!(Control::SubtitleDelay { value: -2.5 }.valid());
        assert!(!Control::SubtitleDelay { value: 90.0 }.valid());
        assert!(Control::AddSubtitleUrl {
            url: "https://host/sub.vtt".into()
        }
        .valid());
        assert!(!Control::AddSubtitleUrl {
            url: "file:///etc/passwd".into()
        }
        .valid());
    }

    #[test]
    fn validates_http_urls_and_headers_strictly() {
        assert!(validate_http_url("http://host/stream.m3u8").is_ok());
        assert!(validate_http_url("https://host/stream.mp4").is_ok());
        assert_eq!(validate_http_url("file:///C:/test.mp4"), Err("invalid-url"));
        assert_eq!(validate_http_url("http://host/a\r\nb"), Err("invalid-url"));

        let mut ok_headers = HashMap::new();
        ok_headers.insert("User-Agent".into(), "TestAgent/1.0".into());
        assert!(validate_headers(Some(ok_headers)).is_ok());

        let mut bad_headers = HashMap::new();
        bad_headers.insert("Bad Header".into(), "value".into());
        assert_eq!(validate_headers(Some(bad_headers)), Err("invalid-headers"));

        let mut crlf_headers = HashMap::new();
        crlf_headers.insert("X-Test".into(), "a\r\nb".into());
        assert_eq!(validate_headers(Some(crlf_headers)), Err("invalid-headers"));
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
            let value = fixture.resolve(None).unwrap();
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
        let player = Player::new(
            &api,
            0,
            &OpenConfig {
                hardware: false,
                ..OpenConfig::default()
            },
        )
        .unwrap();
        assert_eq!(player.get("mpv-version").as_deref(), Some("mpv v0.42.0"));
    }
}
