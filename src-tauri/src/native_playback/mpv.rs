#[cfg(windows)]
use libloading::os::windows::{
    Library, LOAD_LIBRARY_SEARCH_DEFAULT_DIRS, LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR,
};
#[cfg(target_os = "linux")]
use libloading::Library;
use std::{
    ffi::{c_char, c_int, c_void, CStr, CString},
    path::Path,
    ptr,
};

type Handle = *mut c_void;

#[repr(C)]
struct RawEvent {
    id: c_int,
    error: c_int,
    reply: u64,
    data: *mut c_void,
}

#[repr(C)]
struct EndFile {
    reason: c_int,
    error: c_int,
}

pub(super) enum Event {
    Ready,
    Ended,
    Failed,
    Other,
    None,
}

pub(super) struct Api {
    _library: Library,
    create: unsafe extern "C" fn() -> Handle,
    initialize: unsafe extern "C" fn(Handle) -> c_int,
    destroy: unsafe extern "C" fn(Handle),
    option: unsafe extern "C" fn(Handle, *const c_char, *const c_char) -> c_int,
    command: unsafe extern "C" fn(Handle, *const *const c_char) -> c_int,
    property: unsafe extern "C" fn(Handle, *const c_char) -> *mut c_char,
    set_property: unsafe extern "C" fn(Handle, *const c_char, *const c_char) -> c_int,
    free: unsafe extern "C" fn(*mut c_void),
    wait_event: unsafe extern "C" fn(Handle, f64) -> *const RawEvent,
}

#[cfg(windows)]
fn load_library(path: &Path) -> Result<Library, &'static str> {
    if !path.is_absolute() {
        return Err("library-path");
    }
    // The path is the app's resource path. Dependency lookup excludes the working directory.
    unsafe {
        Library::load_with_flags(
            path,
            LOAD_LIBRARY_SEARCH_DLL_LOAD_DIR | LOAD_LIBRARY_SEARCH_DEFAULT_DIRS,
        )
    }
    .map_err(|_| "library-load")
}

#[cfg(target_os = "linux")]
fn load_library(_path: &Path) -> Result<Library, &'static str> {
    if let Some(custom) = std::env::var_os("IPTV_TAURI_LIBMPV_PATH").filter(|v| !v.is_empty()) {
        return unsafe { Library::new(custom) }.map_err(|_| {
            "failed to load libmpv from IPTV_TAURI_LIBMPV_PATH (install mpv-libs or check path)"
        });
    }
    for candidate in ["libmpv.so.2", "libmpv.so"] {
        if let Ok(library) = unsafe { Library::new(candidate) } {
            return Ok(library);
        }
    }
    Err("libmpv not found (install mpv-libs or set IPTV_TAURI_LIBMPV_PATH)")
}

impl Api {
    pub(super) fn load(path: &Path) -> Result<Self, &'static str> {
        let library = load_library(path)?;
        macro_rules! symbol {
            ($name:literal) => {{
                // Names and signatures match mpv/client.h from the pinned build.
                *unsafe { library.get(concat!($name, "\0").as_bytes()) }
                    .map_err(|_| "library-symbol")?
            }};
        }
        let version: unsafe extern "C" fn() -> std::ffi::c_ulong =
            symbol!("mpv_client_api_version");
        #[cfg(windows)]
        let version_ok = unsafe { version() } == ((2 << 16) | 6);
        #[cfg(target_os = "linux")]
        let version_ok = (unsafe { version() } >> 16) == 2;
        if !version_ok {
            return Err("library-version");
        }
        Ok(Self {
            create: symbol!("mpv_create"),
            initialize: symbol!("mpv_initialize"),
            destroy: symbol!("mpv_terminate_destroy"),
            option: symbol!("mpv_set_option_string"),
            command: symbol!("mpv_command"),
            property: symbol!("mpv_get_property_string"),
            set_property: symbol!("mpv_set_property_string"),
            free: symbol!("mpv_free"),
            wait_event: symbol!("mpv_wait_event"),
            _library: library,
        })
    }
}

pub(super) struct Player<'a> {
    api: &'a Api,
    handle: Handle,
}

impl<'a> Player<'a> {
    pub(super) fn new(api: &'a Api, window: usize, hardware: bool) -> Result<Self, &'static str> {
        let handle = unsafe { (api.create)() };
        if handle.is_null() {
            return Err("player-create");
        }
        let player = Self { api, handle };
        let window_str = window.to_string();
        #[cfg(windows)]
        let gpu_context = "d3d11";
        #[cfg(target_os = "linux")]
        let gpu_context = "auto";
        #[cfg(windows)]
        let hwdec = if hardware { "d3d11va" } else { "no" };
        #[cfg(target_os = "linux")]
        let hwdec = if hardware { "auto-safe" } else { "no" };
        let mut options = vec![
            ("config", "no"),
            ("load-scripts", "no"),
            ("osc", "no"),
            ("ytdl", "no"),
            ("input-default-bindings", "no"),
            ("input-vo-keyboard", "no"),
            ("input-cursor", "no"),
            ("autoload-files", "no"),
            ("sub-auto", "no"),
            ("audio-file-auto", "no"),
            ("network-timeout", "8"),
            ("vo", "gpu"),
            ("gpu-context", gpu_context),
            ("hwdec", hwdec),
        ];
        if cfg!(windows) || window != 0 {
            options.push(("wid", window_str.as_str()));
        }
        for (name, value) in options {
            let name = CString::new(name).map_err(|_| "player-option")?;
            let value = CString::new(value).map_err(|_| "player-option")?;
            let result = unsafe { (api.option)(handle, name.as_ptr(), value.as_ptr()) };
            if result < 0 {
                return Err("player-option");
            }
        }
        if unsafe { (api.initialize)(handle) } < 0 {
            return Err("player-init");
        }
        Ok(player)
    }

    pub(super) fn command(&self, args: &[&str]) -> Result<(), &'static str> {
        let strings = args
            .iter()
            .map(|arg| CString::new(*arg))
            .collect::<Result<Vec<_>, _>>()
            .map_err(|_| "player-command")?;
        let mut pointers: Vec<_> = strings.iter().map(|value| value.as_ptr()).collect();
        pointers.push(ptr::null());
        let result = unsafe { (self.api.command)(self.handle, pointers.as_ptr()) };
        (result >= 0).then_some(()).ok_or("player-command")
    }

    pub(super) fn set(&self, name: &str, value: &str) -> Result<(), &'static str> {
        let name = CString::new(name).map_err(|_| "player-property")?;
        let value = CString::new(value).map_err(|_| "player-property")?;
        let result = unsafe { (self.api.set_property)(self.handle, name.as_ptr(), value.as_ptr()) };
        (result >= 0).then_some(()).ok_or("player-property")
    }

    pub(super) fn get(&self, name: &str) -> Option<String> {
        let name = CString::new(name).ok()?;
        let value = unsafe { (self.api.property)(self.handle, name.as_ptr()) };
        if value.is_null() {
            return None;
        }
        let string = unsafe { CStr::from_ptr(value) }
            .to_string_lossy()
            .into_owned();
        unsafe { (self.api.free)(value.cast()) };
        Some(string)
    }

    pub(super) fn event(&self) -> Event {
        // mpv owns this event and its data until the next wait on this handle.
        let event = unsafe { &*(self.api.wait_event)(self.handle, 0.0) };
        match event.id {
            0 => Event::None,
            1 => Event::Failed,
            7 if !event.data.is_null() => {
                let end = unsafe { &*event.data.cast::<EndFile>() };
                if end.error < 0 || end.reason == 4 {
                    Event::Failed
                } else {
                    Event::Ended
                }
            }
            8 => Event::Ready,
            _ => Event::Other,
        }
    }
}

impl Drop for Player<'_> {
    fn drop(&mut self) {
        unsafe { (self.api.destroy)(self.handle) };
    }
}
