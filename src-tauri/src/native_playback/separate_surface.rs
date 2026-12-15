use std::{
    io, ptr,
    sync::atomic::{AtomicUsize, Ordering},
};
use windows_sys::Win32::{
    Foundation::{HWND, POINT, RECT},
    Graphics::Gdi::ClientToScreen,
    UI::WindowsAndMessaging::{
        CreateWindowExW, DestroyWindow, GetClientRect, GetForegroundWindow, IsIconic,
        IsWindowVisible, SetWindowPos, SWP_HIDEWINDOW, SWP_NOACTIVATE, SWP_NOMOVE, SWP_NOSIZE,
        SWP_NOZORDER, SWP_SHOWWINDOW, WS_CLIPCHILDREN, WS_DISABLED, WS_EX_NOACTIVATE,
        WS_EX_TOOLWINDOW, WS_POPUP,
    },
};

use super::surface::STATIC_CLASS;

pub(super) struct SeparateSurface {
    handle: AtomicUsize,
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
        })
    }

    pub(super) fn handle(&self) -> usize {
        self.handle.load(Ordering::Relaxed)
    }

    pub(super) fn align(&self, overlay: HWND) {
        let window = self.handle() as HWND;
        if window.is_null() {
            return;
        }
        let mut rect = RECT::default();
        let mut origin = POINT::default();
        unsafe {
            if GetForegroundWindow() != overlay
                || IsIconic(overlay) != 0
                || IsWindowVisible(overlay) == 0
                || GetClientRect(overlay, &mut rect) == 0
                || rect.right <= 0
                || rect.bottom <= 0
                || ClientToScreen(overlay, &mut origin) == 0
            {
                self.hide();
                return;
            }
            SetWindowPos(
                window,
                overlay,
                origin.x,
                origin.y,
                rect.right,
                rect.bottom,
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
}
