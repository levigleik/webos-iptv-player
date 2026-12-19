use serde::Deserialize;
use std::{
    io, ptr,
    sync::{
        atomic::{AtomicBool, AtomicUsize, Ordering},
        Mutex,
    },
};
use windows_sys::Win32::{
    Foundation::{HWND, POINT, RECT},
    Graphics::Gdi::ClientToScreen,
    UI::WindowsAndMessaging::{
        CreateWindowExW, DestroyWindow, GetClientRect, IsIconic, IsWindowVisible, SetWindowPos,
        SWP_HIDEWINDOW, SWP_NOACTIVATE, SWP_NOMOVE, SWP_NOSIZE, SWP_NOZORDER, SWP_SHOWWINDOW,
        WS_CLIPCHILDREN, WS_DISABLED, WS_EX_NOACTIVATE, WS_EX_TOOLWINDOW, WS_POPUP,
    },
};

use super::surface::STATIC_CLASS;

#[derive(Clone, Copy, Debug, Deserialize, PartialEq, Eq)]
#[serde(rename_all = "camelCase")]
pub(crate) struct SurfaceRect {
    pub(crate) x: i32,
    pub(crate) y: i32,
    pub(crate) width: i32,
    pub(crate) height: i32,
}

impl SurfaceRect {
    pub(crate) fn valid(self) -> bool {
        self.width > 0 && self.height > 0 && self.width <= 16_384 && self.height <= 16_384
    }
}

pub(super) struct SeparateSurface {
    handle: AtomicUsize,
    active: AtomicBool,
    rect: Mutex<Option<SurfaceRect>>,
}

impl SeparateSurface {
    // Window management stays on the Tauri UI thread. libmpv gets only the HWND.
    pub(super) fn create() -> io::Result<Self> {
        let window = unsafe {
            CreateWindowExW(
                WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW,
                STATIC_CLASS.as_ptr(),
                ptr::null(),
                WS_POPUP | WS_DISABLED | WS_CLIPCHILDREN,
                0,
                0,
                0,
                0,
                // An owned popup is always above its owner.
                ptr::null_mut(),
                ptr::null_mut(),
                ptr::null_mut(),
                ptr::null(),
            )
        };
        if window.is_null() {
            return Err(io::Error::last_os_error());
        }
        Ok(Self {
            handle: AtomicUsize::new(window as usize),
            active: AtomicBool::new(false),
            rect: Mutex::new(None),
        })
    }

    pub(super) fn handle(&self) -> usize {
        self.handle.load(Ordering::Relaxed)
    }

    pub(super) fn set_active(&self, active: bool) {
        self.active.store(active, Ordering::Release);
        if !active {
            self.hide();
        }
    }

    pub(super) fn set_rect(&self, rect: Option<SurfaceRect>) {
        if let Ok(mut guard) = self.rect.lock() {
            *guard = rect;
        }
    }

    pub(super) fn align(&self, overlay: HWND) {
        let window = self.handle() as HWND;
        if window.is_null() {
            return;
        }
        if !self.active.load(Ordering::Acquire) {
            self.hide();
            return;
        }
        let mut client = RECT::default();
        let mut origin = POINT::default();
        unsafe {
            if IsIconic(overlay) != 0
                || IsWindowVisible(overlay) == 0
                || GetClientRect(overlay, &mut client) == 0
                || client.right <= 0
                || client.bottom <= 0
                || ClientToScreen(overlay, &mut origin) == 0
            {
                self.hide();
                return;
            }
            let target = self.rect.lock().ok().and_then(|guard| *guard);
            let (x, y, width, height) = match target {
                Some(r) if r.valid() => (
                    origin.x.saturating_add(r.x),
                    origin.y.saturating_add(r.y),
                    r.width,
                    r.height,
                ),
                _ => (origin.x, origin.y, client.right, client.bottom),
            };
            SetWindowPos(
                window,
                overlay,
                x,
                y,
                width,
                height,
                SWP_NOACTIVATE | SWP_SHOWWINDOW,
            );
        }
    }

    pub(super) fn hide(&self) {
        let window = self.handle() as HWND;
        if !window.is_null() {
            unsafe {
                SetWindowPos(
                    window,
                    ptr::null_mut(),
                    0,
                    0,
                    0,
                    0,
                    SWP_NOACTIVATE | SWP_HIDEWINDOW | SWP_NOMOVE | SWP_NOSIZE | SWP_NOZORDER,
                );
            }
        }
    }

    pub(super) fn destroy(&self) {
        self.active.store(false, Ordering::Release);
        let window = self.handle.swap(0, Ordering::Relaxed) as HWND;
        if !window.is_null() {
            unsafe { DestroyWindow(window) };
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        GetWindow, GetWindowLongW, IsWindow, GWL_EXSTYLE, GW_OWNER,
    };

    #[test]
    fn creates_a_hidden_unowned_tool_window_and_releases_it() {
        let host = SeparateSurface::create().unwrap();
        let window = host.handle() as HWND;
        let style = unsafe { GetWindowLongW(window, GWL_EXSTYLE) } as u32;
        let owner = unsafe { GetWindow(window, GW_OWNER) };
        let visible = unsafe { IsWindowVisible(window) };
        host.set_rect(Some(SurfaceRect {
            x: 10,
            y: 20,
            width: 640,
            height: 360,
        }));
        host.set_active(true);
        host.set_active(false);
        host.destroy();
        host.destroy();
        assert_eq!(
            style & (WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW),
            WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW
        );
        assert!(owner.is_null());
        assert_eq!(visible, 0);
        assert_eq!(host.handle(), 0);
        assert_eq!(unsafe { IsWindow(window) }, 0);
    }

    #[test]
    fn validates_surface_rect_bounds() {
        assert!(SurfaceRect {
            x: 0,
            y: 0,
            width: 640,
            height: 360
        }
        .valid());
        assert!(!SurfaceRect {
            x: 0,
            y: 0,
            width: 0,
            height: 360
        }
        .valid());
        assert!(!SurfaceRect {
            x: 0,
            y: 0,
            width: 20_000,
            height: 360
        }
        .valid());
    }
}
