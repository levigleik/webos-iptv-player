use std::{io, ptr};
use windows_sys::Win32::{
    Foundation::{HWND, RECT},
    UI::WindowsAndMessaging::{
        CreateWindowExW, GetClientRect, SetWindowPos, HWND_BOTTOM, SWP_NOACTIVATE, WS_CHILD,
        WS_CLIPSIBLINGS, WS_DISABLED, WS_VISIBLE,
    },
};

pub(super) const STATIC_CLASS: [u16; 7] = [83, 84, 65, 84, 73, 67, 0];

pub(super) fn create(parent: HWND) -> io::Result<usize> {
    // The parent is Tauri's live main HWND. Create and resize run on its event thread.
    let child = unsafe {
        CreateWindowExW(
            0,
            STATIC_CLASS.as_ptr(),
            ptr::null(),
            WS_CHILD | WS_CLIPSIBLINGS | WS_DISABLED | WS_VISIBLE,
            0,
            0,
            0,
            0,
            parent,
            ptr::null_mut(),
            ptr::null_mut(),
            ptr::null(),
        )
    };
    if child.is_null() {
        return Err(io::Error::last_os_error());
    }
    resize(parent as usize, child as usize);
    Ok(child as usize)
}

pub(super) fn resize(parent: usize, child: usize) {
    let mut rect = RECT::default();
    unsafe {
        if GetClientRect(parent as HWND, &mut rect) != 0 {
            SetWindowPos(
                child as HWND,
                HWND_BOTTOM,
                0,
                0,
                rect.right,
                rect.bottom,
                SWP_NOACTIVATE,
            );
        }
    }
}
