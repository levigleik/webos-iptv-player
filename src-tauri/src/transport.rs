use percent_encoding::percent_decode_str;
use serde::Serialize;
use std::{
    collections::HashSet,
    path::PathBuf,
    sync::{Arc, RwLock},
};
use tauri::{App, AppHandle, Manager};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::{TcpListener, TcpStream},
    sync::mpsc,
};
use url::Url;

use crate::local_playlists;

const DEFAULT_MAX_BYTES: usize = 256 * 1024 * 1024;
const MAX_REQUEST_HEAD_BYTES: usize = 32 * 1024;
const MAX_REQUEST_BODY_BYTES: usize = 1024 * 1024;
const DEFAULT_TIMEOUT_MS: u32 = 30_000;
const MIN_TIMEOUT_MS: u32 = 1_000;
const MAX_TIMEOUT_MS: u32 = 120_000;
const MAX_REDIRECTS: usize = 5;

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub(crate) struct TransportConfig {
    pub(crate) base_url: String,
    pub(crate) token: String,
}

#[derive(Clone)]
pub(crate) struct TransportState {
    base_url: String,
    token: String,
    app_origin: String,
    fixture_origins: Vec<String>,
    allowed_origins: Arc<RwLock<HashSet<String>>>,
    playlists_dir: PathBuf,
}

pub(crate) fn normalize_origin(raw: &str) -> Option<String> {
    let parsed = Url::parse(raw).ok()?;
    let scheme = parsed.scheme();
    if scheme != "http" && scheme != "https" {
        return None;
    }
    let host = parsed.host_str()?.to_ascii_lowercase();
    let port = parsed.port_or_known_default()?;
    Some(format!("{scheme}://{host}:{port}"))
}

fn constant_time_eq(a: &str, b: &str) -> bool {
    let a = a.as_bytes();
    let b = b.as_bytes();
    if a.len() != b.len() {
        return false;
    }
    let mut diff = 0u8;
    for (&x, &y) in a.iter().zip(b.iter()) {
        diff |= x ^ y;
    }
    diff == 0
}

fn generate_token() -> Result<String, &'static str> {
    let mut bytes = [0u8; 16];
    getrandom::fill(&mut bytes).map_err(|_| "transport-rng")?;
    let mut hex = String::with_capacity(32);
    for byte in bytes {
        use std::fmt::Write;
        let _ = write!(&mut hex, "{byte:02x}");
    }
    Ok(hex)
}

fn strip_sensitive_headers(headers: &mut Vec<(String, String)>) {
    headers.retain(|(name, _)| {
        !name.eq_ignore_ascii_case("authorization")
            && !name.eq_ignore_ascii_case("cookie")
            && !name.eq_ignore_ascii_case("x-fixture-token")
            && !name.eq_ignore_ascii_case("api-key")
    });
}

fn is_forwarded_request_header(name: &str) -> bool {
    let lower = name.to_ascii_lowercase();
    !matches!(
        lower.as_str(),
        "host"
            | "origin"
            | "accept-encoding"
            | "connection"
            | "keep-alive"
            | "proxy-authenticate"
            | "proxy-authorization"
            | "te"
            | "trailers"
            | "transfer-encoding"
            | "upgrade"
            | "content-length"
            | "x-max-bytes"
            | "x-timeout-ms"
    )
}

fn status_reason(code: u16) -> &'static str {
    match code {
        200 => "OK",
        204 => "No Content",
        206 => "Partial Content",
        400 => "Bad Request",
        401 => "Unauthorized",
        403 => "Forbidden",
        404 => "Not Found",
        405 => "Method Not Allowed",
        413 => "Payload Too Large",
        500 => "Internal Server Error",
        501 => "Not Implemented",
        502 => "Bad Gateway",
        504 => "Gateway Timeout",
        _ => "Status",
    }
}

async fn write_simple_response(
    stream: &mut TcpStream,
    app_origin: &str,
    status: u16,
    content_type: &str,
    body: &[u8],
) {
    let head = format!(
        "HTTP/1.1 {status} {}\r\n\
         Content-Type: {content_type}\r\n\
         Content-Length: {}\r\n\
         Access-Control-Allow-Origin: {app_origin}\r\n\
         Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n\
         Access-Control-Allow-Headers: *\r\n\
         Vary: Origin\r\n\
         Connection: close\r\n\r\n",
        status_reason(status),
        body.len()
    );
    let _ = stream.write_all(head.as_bytes()).await;
    if !body.is_empty() {
        let _ = stream.write_all(body).await;
    }
    let _ = stream.shutdown().await;
}

fn parse_query_url(query: Option<&str>) -> Option<String> {
    let query = query?;
    for pair in query.split('&') {
        let mut parts = pair.splitn(2, '=');
        let key = parts.next()?;
        let val = parts.next().unwrap_or("");
        if key == "url" {
            let decoded = percent_decode_str(val).decode_utf8().ok()?;
            return Some(decoded.into_owned());
        }
    }
    None
}

fn find_header_end(buf: &[u8]) -> Option<usize> {
    buf.windows(4).position(|w| w == b"\r\n\r\n").map(|i| i + 4)
}

async fn handle_connection(mut stream: TcpStream, state: Arc<TransportState>) {
    let mut buf = Vec::with_capacity(4096);
    let mut temp = [0u8; 4096];
    let head_end = loop {
        match stream.read(&mut temp).await {
            Ok(0) => return,
            Ok(n) => {
                buf.extend_from_slice(&temp[..n]);
                if let Some(pos) = find_header_end(&buf) {
                    break pos;
                }
                if buf.len() > MAX_REQUEST_HEAD_BYTES {
                    write_simple_response(
                        &mut stream,
                        &state.app_origin,
                        400,
                        "text/plain",
                        b"head-too-large",
                    )
                    .await;
                    return;
                }
            }
            Err(_) => return,
        }
    };

    let Ok(head_str) = std::str::from_utf8(&buf[..head_end - 4]) else {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            400,
            "text/plain",
            b"bad-request",
        )
        .await;
        return;
    };
    let mut lines = head_str.split("\r\n");
    let Some(req_line) = lines.next() else {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            400,
            "text/plain",
            b"bad-request",
        )
        .await;
        return;
    };
    let mut parts = req_line.split_whitespace();
    let (Some(method), Some(raw_target)) = (parts.next(), parts.next()) else {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            400,
            "text/plain",
            b"bad-request",
        )
        .await;
        return;
    };

    if method == "OPTIONS" {
        write_simple_response(&mut stream, &state.app_origin, 204, "text/plain", b"").await;
        return;
    }

    let mut headers = Vec::new();
    let mut content_length: usize = 0;
    let mut max_bytes = DEFAULT_MAX_BYTES;
    let mut timeout_ms = DEFAULT_TIMEOUT_MS;
    for line in lines {
        if let Some((name, val)) = line.split_once(':') {
            let name = name.trim();
            let val = val.trim();
            if name.eq_ignore_ascii_case("content-length") {
                content_length = val.parse().unwrap_or(0);
            } else if name.eq_ignore_ascii_case("x-max-bytes") {
                if let Ok(n) = val.parse::<usize>() {
                    max_bytes = n.min(DEFAULT_MAX_BYTES);
                }
            } else if name.eq_ignore_ascii_case("x-timeout-ms") {
                if let Ok(ms) = val.parse::<u32>() {
                    timeout_ms = ms.clamp(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS);
                }
            } else if is_forwarded_request_header(name)
                && !val.bytes().any(|b| b == b'\r' || b == b'\n' || b == 0)
            {
                headers.push((name.to_owned(), val.to_owned()));
            }
        }
    }

    let (path, query) = match raw_target.split_once('?') {
        Some((p, q)) => (p, Some(q)),
        None => (raw_target, None),
    };

    if let Some(rest) = path.strip_prefix("/local-playlist/") {
        let mut segs = rest.splitn(2, '/');
        let token = segs.next().unwrap_or("");
        let id = segs.next().unwrap_or("");
        if !constant_time_eq(token, &state.token) {
            write_simple_response(
                &mut stream,
                &state.app_origin,
                403,
                "text/plain",
                b"forbidden",
            )
            .await;
            return;
        }
        let Ok(file_path) = local_playlists::resolve_playlist_path(&state.playlists_dir, id) else {
            write_simple_response(
                &mut stream,
                &state.app_origin,
                400,
                "text/plain",
                b"invalid-playlist-id",
            )
            .await;
            return;
        };
        match tokio::fs::read(&file_path).await {
            Ok(data) => {
                write_simple_response(
                    &mut stream,
                    &state.app_origin,
                    200,
                    "application/x-mpegurl; charset=utf-8",
                    &data,
                )
                .await;
            }
            Err(_) => {
                write_simple_response(
                    &mut stream,
                    &state.app_origin,
                    404,
                    "text/plain",
                    b"not-found",
                )
                .await;
            }
        }
        return;
    }

    let Some(token) = path.strip_prefix("/proxy/") else {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            404,
            "text/plain",
            b"not-found",
        )
        .await;
        return;
    };
    if !constant_time_eq(token, &state.token) {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            403,
            "text/plain",
            b"forbidden",
        )
        .await;
        return;
    }

    if method != "GET" && method != "POST" && method != "HEAD" {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            405,
            "text/plain",
            b"method-not-allowed",
        )
        .await;
        return;
    }

    let Some(target_raw) = parse_query_url(query) else {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            400,
            "text/plain",
            b"missing-url",
        )
        .await;
        return;
    };
    let Some(origin) = normalize_origin(&target_raw) else {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            400,
            "text/plain",
            b"invalid-url",
        )
        .await;
        return;
    };
    let allowed = state
        .allowed_origins
        .read()
        .map(|set| set.contains(&origin))
        .unwrap_or(false);
    if !allowed {
        write_simple_response(
            &mut stream,
            &state.app_origin,
            403,
            "text/plain",
            b"origin-not-allowed",
        )
        .await;
        return;
    }

    let mut req_body = Vec::new();
    if method == "POST" && content_length > 0 {
        if content_length > MAX_REQUEST_BODY_BYTES {
            write_simple_response(
                &mut stream,
                &state.app_origin,
                413,
                "text/plain",
                b"body-too-large",
            )
            .await;
            return;
        }
        req_body.extend_from_slice(&buf[head_end..]);
        while req_body.len() < content_length {
            match stream.read(&mut temp).await {
                Ok(0) | Err(_) => return,
                Ok(n) => {
                    let need = (content_length - req_body.len()).min(n);
                    req_body.extend_from_slice(&temp[..need]);
                }
            }
        }
        req_body.truncate(content_length);
    }

    {
        match upstream::fetch_stream(
            method.to_owned(),
            target_raw,
            headers,
            req_body,
            max_bytes,
            timeout_ms,
        )
        .await
        {
            Ok(mut upstream) => {
                let mut head = format!(
                    "HTTP/1.1 {} {}\r\n\
                     Access-Control-Allow-Origin: {}\r\n\
                     Access-Control-Allow-Methods: GET, POST, OPTIONS\r\n\
                     Access-Control-Allow-Headers: *\r\n\
                     Vary: Origin\r\n\
                     Connection: close\r\n",
                    upstream.status,
                    status_reason(upstream.status),
                    state.app_origin
                );
                if let Some(ct) = upstream.content_type {
                    if !ct.bytes().any(|b| b == b'\r' || b == b'\n') {
                        head.push_str(&format!("Content-Type: {ct}\r\n"));
                    }
                }
                if method == "HEAD" {
                    if let Some(len) = upstream.content_length {
                        head.push_str(&format!("Content-Length: {len}\r\n"));
                    }
                    head.push_str("\r\n");
                    let _ = stream.write_all(head.as_bytes()).await;
                    let _ = stream.shutdown().await;
                    return;
                }
                head.push_str("Transfer-Encoding: chunked\r\n\r\n");
                if stream.write_all(head.as_bytes()).await.is_err() {
                    return;
                }
                while let Some(item) = upstream.rx.recv().await {
                    match item {
                        upstream::StreamItem::Chunk(chunk) => {
                            if chunk.is_empty() {
                                continue;
                            }
                            let size_line = format!("{:x}\r\n", chunk.len());
                            if stream.write_all(size_line.as_bytes()).await.is_err()
                                || stream.write_all(&chunk).await.is_err()
                                || stream.write_all(b"\r\n").await.is_err()
                            {
                                return;
                            }
                        }
                        upstream::StreamItem::Eof => {
                            let _ = stream.write_all(b"0\r\n\r\n").await;
                            let _ = stream.shutdown().await;
                            return;
                        }
                        upstream::StreamItem::Error => {
                            // Close without terminating chunk so fetch() rejects instead of treating truncation as 200 OK.
                            let _ = stream.shutdown().await;
                            return;
                        }
                    }
                }
                let _ = stream.shutdown().await;
            }
            Err(err) => {
                write_simple_response(
                    &mut stream,
                    &state.app_origin,
                    err.status,
                    "text/plain",
                    err.code.as_bytes(),
                )
                .await;
            }
        }
    }
}

#[cfg(windows)]
use winhttp_proxy as upstream;
#[cfg(not(windows))]
use ureq_proxy as upstream;

#[cfg(windows)]
mod winhttp_proxy {
    use super::*;
    use std::{ffi::c_void, ptr};
    use tokio::sync::oneshot;
    use windows_sys::Win32::Networking::WinHttp::{
        WinHttpAddRequestHeaders, WinHttpCloseHandle, WinHttpConnect, WinHttpOpen,
        WinHttpOpenRequest, WinHttpQueryDataAvailable, WinHttpQueryHeaders, WinHttpReadData,
        WinHttpReceiveResponse, WinHttpSendRequest, WinHttpSetOption, WinHttpSetTimeouts,
        WINHTTP_ACCESS_TYPE_AUTOMATIC_PROXY, WINHTTP_ADDREQ_FLAG_ADD, WINHTTP_ADDREQ_FLAG_REPLACE,
        WINHTTP_DISABLE_REDIRECTS, WINHTTP_FLAG_SECURE, WINHTTP_OPTION_DISABLE_FEATURE,
        WINHTTP_QUERY_CONTENT_LENGTH, WINHTTP_QUERY_CONTENT_TYPE, WINHTTP_QUERY_FLAG_NUMBER,
        WINHTTP_QUERY_LOCATION, WINHTTP_QUERY_STATUS_CODE,
    };

    pub(super) struct ProxyError {
        pub(super) status: u16,
        pub(super) code: &'static str,
    }

    pub(super) enum StreamItem {
        Chunk(Vec<u8>),
        Eof,
        Error,
    }

    pub(super) struct UpstreamStream {
        pub(super) status: u16,
        pub(super) content_type: Option<String>,
        pub(super) content_length: Option<u64>,
        pub(super) rx: mpsc::Receiver<StreamItem>,
    }

    struct WinHttpHandle(*mut c_void);
    unsafe impl Send for WinHttpHandle {}

    impl Drop for WinHttpHandle {
        fn drop(&mut self) {
            if !self.0.is_null() {
                unsafe {
                    WinHttpCloseHandle(self.0);
                }
            }
        }
    }

    fn to_wide(s: &str) -> Vec<u16> {
        s.encode_utf16().chain(std::iter::once(0)).collect()
    }

    fn query_u32_header(request: *mut c_void, query: u32) -> Option<u32> {
        let mut value: u32 = 0;
        let mut size = std::mem::size_of::<u32>() as u32;
        let ok = unsafe {
            WinHttpQueryHeaders(
                request,
                query | WINHTTP_QUERY_FLAG_NUMBER,
                ptr::null(),
                (&mut value as *mut u32).cast(),
                &mut size,
                ptr::null_mut(),
            )
        };
        (ok != 0).then_some(value)
    }

    fn query_string_header(request: *mut c_void, query: u32) -> Option<String> {
        let mut size: u32 = 0;
        unsafe {
            WinHttpQueryHeaders(
                request,
                query,
                ptr::null(),
                ptr::null_mut(),
                &mut size,
                ptr::null_mut(),
            );
        }
        if size == 0 || size > 16_384 {
            return None;
        }
        let mut buf = vec![0u16; (size as usize / 2) + 1];
        let ok = unsafe {
            WinHttpQueryHeaders(
                request,
                query,
                ptr::null(),
                buf.as_mut_ptr().cast(),
                &mut size,
                ptr::null_mut(),
            )
        };
        if ok == 0 {
            return None;
        }
        let len = buf.iter().position(|&c| c == 0).unwrap_or(buf.len());
        String::from_utf16(&buf[..len]).ok()
    }

    pub(super) async fn fetch_stream(
        method: String,
        initial_url: String,
        headers: Vec<(String, String)>,
        body: Vec<u8>,
        max_bytes: usize,
        timeout_ms: u32,
    ) -> Result<UpstreamStream, ProxyError> {
        let (head_tx, head_rx) = oneshot::channel();
        tokio::task::spawn_blocking(move || {
            run_blocking(
                method,
                initial_url,
                headers,
                body,
                max_bytes,
                timeout_ms,
                head_tx,
            );
        });
        head_rx.await.unwrap_or(Err(ProxyError {
            status: 502,
            code: "upstream-closed",
        }))
    }

    fn run_blocking(
        mut method: String,
        initial_url: String,
        mut headers: Vec<(String, String)>,
        mut body: Vec<u8>,
        max_bytes: usize,
        timeout_ms: u32,
        head_tx: oneshot::Sender<Result<UpstreamStream, ProxyError>>,
    ) {
        let ua = to_wide("IPTVPlayerDesktop/1.0");
        let session = WinHttpHandle(unsafe {
            WinHttpOpen(
                ua.as_ptr(),
                WINHTTP_ACCESS_TYPE_AUTOMATIC_PROXY,
                ptr::null(),
                ptr::null(),
                0,
            )
        });
        if session.0.is_null() {
            let _ = head_tx.send(Err(ProxyError {
                status: 502,
                code: "transport-init",
            }));
            return;
        }

        let timeout = timeout_ms as i32;
        unsafe {
            WinHttpSetTimeouts(session.0, timeout, timeout, timeout, timeout);
        }

        let mut current_url = match Url::parse(&initial_url) {
            Ok(u) => u,
            Err(_) => {
                let _ = head_tx.send(Err(ProxyError {
                    status: 400,
                    code: "invalid-url",
                }));
                return;
            }
        };

        for hop in 0..=MAX_REDIRECTS {
            let is_https = current_url.scheme() == "https";
            let Some(host) = current_url.host_str() else {
                let _ = head_tx.send(Err(ProxyError {
                    status: 400,
                    code: "invalid-url",
                }));
                return;
            };
            let Some(port) = current_url.port_or_known_default() else {
                let _ = head_tx.send(Err(ProxyError {
                    status: 400,
                    code: "invalid-url",
                }));
                return;
            };

            let host_w = to_wide(host);
            let conn =
                WinHttpHandle(unsafe { WinHttpConnect(session.0, host_w.as_ptr(), port, 0) });
            if conn.0.is_null() {
                let _ = head_tx.send(Err(ProxyError {
                    status: 502,
                    code: "upstream-connect",
                }));
                return;
            }

            let mut path_and_query = current_url.path().to_owned();
            if let Some(q) = current_url.query() {
                path_and_query.push('?');
                path_and_query.push_str(q);
            }
            let method_w = to_wide(&method);
            let target_w = to_wide(&path_and_query);
            let flags = if is_https { WINHTTP_FLAG_SECURE } else { 0 };
            let request = WinHttpHandle(unsafe {
                WinHttpOpenRequest(
                    conn.0,
                    method_w.as_ptr(),
                    target_w.as_ptr(),
                    ptr::null(),
                    ptr::null(),
                    ptr::null(),
                    flags,
                )
            });
            if request.0.is_null() {
                let _ = head_tx.send(Err(ProxyError {
                    status: 502,
                    code: "upstream-open",
                }));
                return;
            }

            let disable_redirects: u32 = WINHTTP_DISABLE_REDIRECTS;
            unsafe {
                WinHttpSetOption(
                    request.0,
                    WINHTTP_OPTION_DISABLE_FEATURE,
                    (&disable_redirects as *const u32).cast(),
                    std::mem::size_of::<u32>() as u32,
                );
            }

            for (name, value) in &headers {
                let line = to_wide(&format!("{name}: {value}\r\n"));
                unsafe {
                    WinHttpAddRequestHeaders(
                        request.0,
                        line.as_ptr(),
                        u32::MAX,
                        WINHTTP_ADDREQ_FLAG_ADD | WINHTTP_ADDREQ_FLAG_REPLACE,
                    );
                }
            }

            let body_ptr = if body.is_empty() {
                ptr::null()
            } else {
                body.as_ptr().cast()
            };
            let body_len = body.len() as u32;
            let sent = unsafe {
                WinHttpSendRequest(request.0, ptr::null(), 0, body_ptr, body_len, body_len, 0)
            };
            if sent == 0 {
                let err = unsafe { windows_sys::Win32::Foundation::GetLastError() };
                let (status, code) = if err == 12002 {
                    (504, "upstream-timeout")
                } else {
                    (502, "upstream-send")
                };
                let _ = head_tx.send(Err(ProxyError { status, code }));
                return;
            }

            let received = unsafe { WinHttpReceiveResponse(request.0, ptr::null_mut()) };
            if received == 0 {
                let err = unsafe { windows_sys::Win32::Foundation::GetLastError() };
                let (status, code) = if err == 12002 {
                    (504, "upstream-timeout")
                } else {
                    (502, "upstream-response")
                };
                let _ = head_tx.send(Err(ProxyError { status, code }));
                return;
            }

            let status_u32 = query_u32_header(request.0, WINHTTP_QUERY_STATUS_CODE).unwrap_or(502);
            if matches!(status_u32, 301 | 302 | 303 | 307 | 308) {
                if hop == MAX_REDIRECTS {
                    let _ = head_tx.send(Err(ProxyError {
                        status: 502,
                        code: "too-many-redirects",
                    }));
                    return;
                }
                let Some(location) = query_string_header(request.0, WINHTTP_QUERY_LOCATION) else {
                    let _ = head_tx.send(Err(ProxyError {
                        status: 502,
                        code: "invalid-redirect",
                    }));
                    return;
                };
                let Ok(next_url) = current_url.join(location.trim()) else {
                    let _ = head_tx.send(Err(ProxyError {
                        status: 502,
                        code: "invalid-redirect",
                    }));
                    return;
                };
                if next_url.scheme() != "http" && next_url.scheme() != "https" {
                    let _ = head_tx.send(Err(ProxyError {
                        status: 502,
                        code: "invalid-redirect",
                    }));
                    return;
                }
                if normalize_origin(next_url.as_str()) != normalize_origin(current_url.as_str()) {
                    strip_sensitive_headers(&mut headers);
                }
                if status_u32 == 303
                    || ((status_u32 == 301 || status_u32 == 302) && method == "POST")
                {
                    method = "GET".into();
                    body.clear();
                }
                current_url = next_url;
                continue;
            }

            let status = status_u32 as u16;
            let content_type = query_string_header(request.0, WINHTTP_QUERY_CONTENT_TYPE);
            let content_length = query_string_header(request.0, WINHTTP_QUERY_CONTENT_LENGTH)
                .and_then(|s| s.trim().parse::<u64>().ok());

            if let Some(declared) = content_length {
                if declared > max_bytes as u64 {
                    let _ = head_tx.send(Err(ProxyError {
                        status: 413,
                        code: "too-large",
                    }));
                    return;
                }
            }

            let (tx, rx) = mpsc::channel::<StreamItem>(8);
            if head_tx
                .send(Ok(UpstreamStream {
                    status,
                    content_type,
                    content_length,
                    rx,
                }))
                .is_err()
            {
                return;
            }

            if method == "HEAD" {
                return;
            }

            let mut total: usize = 0;
            loop {
                let mut available: u32 = 0;
                let ok = unsafe { WinHttpQueryDataAvailable(request.0, &mut available) };
                if ok == 0 {
                    let _ = tx.blocking_send(StreamItem::Error);
                    return;
                }
                if available == 0 {
                    let _ = tx.blocking_send(StreamItem::Eof);
                    return;
                }
                let to_read = (available as usize).min(65_536);
                let mut buf = vec![0u8; to_read];
                let mut read: u32 = 0;
                let read_ok = unsafe {
                    WinHttpReadData(
                        request.0,
                        buf.as_mut_ptr().cast(),
                        to_read as u32,
                        &mut read,
                    )
                };
                if read_ok == 0 {
                    let _ = tx.blocking_send(StreamItem::Error);
                    return;
                }
                if read == 0 {
                    let _ = tx.blocking_send(StreamItem::Eof);
                    return;
                }
                total = total.saturating_add(read as usize);
                if total > max_bytes {
                    let _ = tx.blocking_send(StreamItem::Error);
                    return;
                }
                buf.truncate(read as usize);
                if tx.blocking_send(StreamItem::Chunk(buf)).is_err() {
                    return;
                }
            }
        }
    }
}

#[cfg(not(windows))]
mod ureq_proxy {
    use super::*;
    use std::{io::Read, time::Duration};
    use tokio::sync::oneshot;

    pub(super) struct ProxyError {
        pub(super) status: u16,
        pub(super) code: &'static str,
    }

    pub(super) enum StreamItem {
        Chunk(Vec<u8>),
        Eof,
        Error,
    }

    pub(super) struct UpstreamStream {
        pub(super) status: u16,
        pub(super) content_type: Option<String>,
        pub(super) content_length: Option<u64>,
        pub(super) rx: mpsc::Receiver<StreamItem>,
    }

    pub(super) async fn fetch_stream(
        method: String,
        initial_url: String,
        headers: Vec<(String, String)>,
        body: Vec<u8>,
        max_bytes: usize,
        timeout_ms: u32,
    ) -> Result<UpstreamStream, ProxyError> {
        let (head_tx, head_rx) = oneshot::channel();
        tokio::task::spawn_blocking(move || {
            run_blocking(
                method,
                initial_url,
                headers,
                body,
                max_bytes,
                timeout_ms,
                head_tx,
            );
        });
        head_rx.await.unwrap_or(Err(ProxyError {
            status: 502,
            code: "upstream-closed",
        }))
    }

    fn transport_error(err: &ureq::Transport) -> ProxyError {
        let timed_out = err.kind() == ureq::ErrorKind::Io
            && std::error::Error::source(err)
                .and_then(|e| e.downcast_ref::<std::io::Error>())
                .is_some_and(|e| {
                    matches!(
                        e.kind(),
                        std::io::ErrorKind::TimedOut | std::io::ErrorKind::WouldBlock
                    )
                });
        match err.kind() {
            _ if timed_out => ProxyError {
                status: 504,
                code: "upstream-timeout",
            },
            ureq::ErrorKind::Dns | ureq::ErrorKind::ConnectionFailed => ProxyError {
                status: 502,
                code: "upstream-connect",
            },
            ureq::ErrorKind::InvalidUrl | ureq::ErrorKind::UnknownScheme => ProxyError {
                status: 400,
                code: "invalid-url",
            },
            _ => ProxyError {
                status: 502,
                code: "upstream-response",
            },
        }
    }

    fn run_blocking(
        mut method: String,
        initial_url: String,
        mut headers: Vec<(String, String)>,
        mut body: Vec<u8>,
        max_bytes: usize,
        timeout_ms: u32,
        head_tx: oneshot::Sender<Result<UpstreamStream, ProxyError>>,
    ) {
        let timeout = Duration::from_millis(timeout_ms as u64);
        let agent = ureq::AgentBuilder::new()
            .redirects(0)
            .timeout_connect(timeout)
            .timeout_read(timeout)
            .timeout_write(timeout)
            .user_agent("IPTVPlayerDesktop/1.0")
            .build();

        let mut current_url = match Url::parse(&initial_url) {
            Ok(u) if u.scheme() == "http" || u.scheme() == "https" => u,
            _ => {
                let _ = head_tx.send(Err(ProxyError {
                    status: 400,
                    code: "invalid-url",
                }));
                return;
            }
        };

        for hop in 0..=MAX_REDIRECTS {
            let mut request = agent.request_url(&method, &current_url);
            for (name, value) in &headers {
                request = request.set(name, value);
            }
            let result = if body.is_empty() {
                request.call()
            } else {
                request.send_bytes(&body)
            };
            let response = match result {
                Ok(r) | Err(ureq::Error::Status(_, r)) => r,
                Err(ureq::Error::Transport(t)) => {
                    let _ = head_tx.send(Err(transport_error(&t)));
                    return;
                }
            };

            let status = response.status();
            if matches!(status, 301 | 302 | 303 | 307 | 308) {
                if hop == MAX_REDIRECTS {
                    let _ = head_tx.send(Err(ProxyError {
                        status: 502,
                        code: "too-many-redirects",
                    }));
                    return;
                }
                let next_url = response
                    .header("location")
                    .and_then(|location| current_url.join(location.trim()).ok())
                    .filter(|u| u.scheme() == "http" || u.scheme() == "https");
                let Some(next_url) = next_url else {
                    let _ = head_tx.send(Err(ProxyError {
                        status: 502,
                        code: "invalid-redirect",
                    }));
                    return;
                };
                if normalize_origin(next_url.as_str()) != normalize_origin(current_url.as_str()) {
                    strip_sensitive_headers(&mut headers);
                }
                if status == 303 || ((status == 301 || status == 302) && method == "POST") {
                    method = "GET".into();
                    body.clear();
                }
                current_url = next_url;
                continue;
            }

            let content_type = response.header("content-type").map(str::to_owned);
            let content_length = response
                .header("content-length")
                .and_then(|s| s.trim().parse::<u64>().ok());
            if content_length.is_some_and(|declared| declared > max_bytes as u64) {
                let _ = head_tx.send(Err(ProxyError {
                    status: 413,
                    code: "too-large",
                }));
                return;
            }

            let (tx, rx) = mpsc::channel::<StreamItem>(8);
            if head_tx
                .send(Ok(UpstreamStream {
                    status,
                    content_type,
                    content_length,
                    rx,
                }))
                .is_err()
            {
                return;
            }
            if method == "HEAD" {
                return;
            }

            let mut reader = response.into_reader();
            let mut total: usize = 0;
            loop {
                let mut buf = vec![0u8; 65_536];
                let read = match reader.read(&mut buf) {
                    Ok(0) => {
                        let _ = tx.blocking_send(StreamItem::Eof);
                        return;
                    }
                    Ok(n) => n,
                    Err(_) => {
                        let _ = tx.blocking_send(StreamItem::Error);
                        return;
                    }
                };
                total = total.saturating_add(read);
                if total > max_bytes {
                    let _ = tx.blocking_send(StreamItem::Error);
                    return;
                }
                buf.truncate(read);
                if tx.blocking_send(StreamItem::Chunk(buf)).is_err() {
                    return;
                }
            }
        }
    }
}

pub(crate) fn install(app: &App, app_origin: String) -> Result<(), Box<dyn std::error::Error>> {
    let token = generate_token()?;
    let playlists_dir = local_playlists::playlists_dir(app.handle())?;
    let mut fixture_origins = Vec::new();
    let mut initial = HashSet::new();
    if std::env::var_os("IPTV_TAURI_FIXTURE_DIR").is_some() {
        for raw in [
            "http://127.0.0.1:38380",
            "http://127.0.0.1:38381",
            "https://127.0.0.1:38382",
        ] {
            if let Some(norm) = normalize_origin(raw) {
                fixture_origins.push(norm.clone());
                initial.insert(norm);
            }
        }
    }

    let listener = std::net::TcpListener::bind("127.0.0.1:0")?;
    listener.set_nonblocking(true)?;
    let port = listener.local_addr()?.port();
    let base_url = format!("http://127.0.0.1:{port}");

    let state = Arc::new(TransportState {
        base_url,
        token,
        app_origin,
        fixture_origins,
        allowed_origins: Arc::new(RwLock::new(initial)),
        playlists_dir,
    });

    let server_state = state.clone();
    tauri::async_runtime::spawn(async move {
        let Ok(listener) = TcpListener::from_std(listener) else {
            return;
        };
        loop {
            let Ok((stream, _)) = listener.accept().await else {
                continue;
            };
            let state = server_state.clone();
            tokio::spawn(async move {
                handle_connection(stream, state).await;
            });
        }
    });

    app.manage(state);
    Ok(())
}

#[tauri::command]
pub(crate) fn transport_config(app: AppHandle) -> Result<TransportConfig, &'static str> {
    let state = app
        .try_state::<Arc<TransportState>>()
        .ok_or("transport-unavailable")?;
    Ok(TransportConfig {
        base_url: state.base_url.clone(),
        token: state.token.clone(),
    })
}

#[tauri::command]
pub(crate) fn transport_allow_origins(
    app: AppHandle,
    origins: Vec<String>,
) -> Result<(), &'static str> {
    if origins.len() > 256 {
        return Err("too-many-origins");
    }
    let state = app
        .try_state::<Arc<TransportState>>()
        .ok_or("transport-unavailable")?;
    let mut next = HashSet::new();
    for origin in &state.fixture_origins {
        next.insert(origin.clone());
    }
    for raw in origins {
        if let Some(norm) = normalize_origin(&raw) {
            next.insert(norm);
        }
    }
    let mut guard = state
        .allowed_origins
        .write()
        .map_err(|_| "transport-unavailable")?;
    *guard = next;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn normalizes_http_and_https_origins_only() {
        assert_eq!(
            normalize_origin("http://Example.COM/path?a=1"),
            Some("http://example.com:80".into())
        );
        assert_eq!(
            normalize_origin("https://host:8443/live"),
            Some("https://host:8443".into())
        );
        assert_eq!(normalize_origin("file:///C:/test.m3u"), None);
        assert_eq!(normalize_origin("javascript:alert(1)"), None);
    }

    #[test]
    fn strips_sensitive_headers_on_cross_origin_redirect() {
        let mut headers = vec![
            ("Authorization".into(), "Bearer secret".into()),
            ("Cookie".into(), "sid=123".into()),
            ("X-Fixture-Token".into(), "test-token".into()),
            ("Api-Key".into(), "key".into()),
            ("Accept".into(), "*/*".into()),
        ];
        strip_sensitive_headers(&mut headers);
        assert_eq!(headers, vec![("Accept".into(), "*/*".into())]);
    }

    #[test]
    fn constant_time_token_check_rejects_mismatches() {
        assert!(constant_time_eq("abcdef", "abcdef"));
        assert!(!constant_time_eq("abcdef", "abcdeg"));
        assert!(!constant_time_eq("abcdef", "abcde"));
    }

    #[test]
    fn strips_accept_encoding_from_forwarded_headers() {
        assert!(!is_forwarded_request_header("Accept-Encoding"));
        assert!(!is_forwarded_request_header("accept-encoding"));
        assert!(is_forwarded_request_header("Accept"));
    }
}
