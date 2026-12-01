// A stream URL's file extension, lowercased (empty if none).
export function extFromUrl(url: string): string {
  return (url.split('?')[0].split('#')[0].match(/\.([a-z0-9]+)$/i)?.[1] ?? '').toLowerCase();
}

const CATCHUP_TIME_PARAM = /^(?:utc|lutc|archive|archive_end|timeshift|timenow)$/i;

export function diagnosticStreamUrl(url: string): string {
  try {
    const parsed = new URL(url);
    if (parsed.username) parsed.username = '***';
    if (parsed.password) parsed.password = '***';

    const parts = parsed.pathname.split('/');
    const route = parts[1]?.toLowerCase();
    if (route === 'live' || route === 'movie' || route === 'series' || route === 'timeshift') {
      if (parts.length > 2) parts[2] = '***';
      if (parts.length > 3) parts[3] = '***';
      parsed.pathname = parts.join('/');
    }

    parsed.searchParams.forEach((value, key) => {
      if (/^(?:start|end|duration|extension|stream)$/i.test(key)) return;
      // Catch-up times are what a position bug report needs, and never secret.
      if (CATCHUP_TIME_PARAM.test(key) && /^\d+$/.test(value)) return;
      parsed.searchParams.set(key, '***');
    });
    return parsed.toString();
  } catch {
    return '(invalid URL)';
  }
}

export function streamUrlMime(url: string): string {
  if (/\.ts(?:[?#]|$)/i.test(url) ||
      /[?&](?:extension|output|output_format)=ts(?:[&#]|$)/i.test(url)) {
    return 'video/mp2t';
  }
  if (/\.flv(?:[?#]|$)/i.test(url) || /[?&]extension=flv(?:[&#]|$)/i.test(url)) {
    return 'video/x-flv';
  }
  if (/\.m3u8?(?:[?#]|$)/i.test(url) ||
      /[?&](?:extension|output|output_format)=m3u8?(?:[&#]|$)/i.test(url)) {
    return 'application/vnd.apple.mpegurl';
  }
  if (/\.mpd(?:[?#]|$)/i.test(url) ||
      /[?&](?:extension|output|output_format)=mpd(?:[&#]|$)/i.test(url)) {
    return 'application/dash+xml';
  }
  return '';
}

export function sniffStreamContentType(contentType: string, prefix: Uint8Array): string {
  const type = contentType.toLowerCase().split(';')[0].trim();
  const genericXml = type === 'application/xml' || type === 'text/xml';
  if (type !== 'application/octet-stream' && !genericXml) return type;

  const packetSizes = [188, 192, 204];
  for (const packetSize of packetSizes) {
    for (let offset = 0; offset + packetSize * 2 < prefix.length; offset++) {
      if (prefix[offset] === 0x47 &&
          prefix[offset + packetSize] === 0x47 &&
          prefix[offset + packetSize * 2] === 0x47) {
        return 'video/mp2t';
      }
    }
  }

  const text = new TextDecoder().decode(prefix.slice(0, 7));
  if (text === '#EXTM3U') return 'application/vnd.apple.mpegurl';
  return isMpdText(new TextDecoder().decode(prefix.slice(0, 512)))
    ? 'application/dash+xml'
    : type;
}

// An XML prologue, comments and a doctype may precede the root element, and the
// root may carry a namespace prefix.
export function isMpdText(xml: string): boolean {
  let text = xml.replace(/^\uFEFF/, '').replace(/^\s+/, '');
  for (;;) {
    let end = -1;
    if (text.indexOf('<?') === 0) end = text.indexOf('?>') + 2;
    else if (text.indexOf('<!--') === 0) end = text.indexOf('-->') + 3;
    else if (text.indexOf('<!') === 0) end = text.indexOf('>') + 1;
    else break;
    if (end <= 0) return false;
    text = text.slice(end).replace(/^\s+/, '');
  }
  return /^<(?:[A-Za-z0-9_.-]+:)?MPD[\s/>]/.test(text);
}
