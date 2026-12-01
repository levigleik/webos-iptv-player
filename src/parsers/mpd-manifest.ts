import type { DashSubtitleSegment } from '../types';

export const PLAYREADY_SCHEME = 'urn:uuid:9a04f079-9840-4286-ab92-e65be0885f95';

export const WIDEVINE_SCHEME = 'urn:uuid:edef8ba9-79d6-4ace-a3c8-27dcd51d21ed';

export const CLEARKEY_SCHEME = 'urn:uuid:e2719d58-a985-b3c9-781a-b030af78d30e';

// localName lookup — an MPD may be served with a default namespace or a prefix,
// and getElementsByTagName() matches the qualified name.
function children(el: Element, name: string): Element[] {
  const out: Element[] = [];
  for (let i = 0; i < el.childNodes.length; i++) {
    const node = el.childNodes[i];
    if (node.nodeType === 1 && (node as Element).localName === name) out.push(node as Element);
  }
  return out;
}

function descendants(el: Element | Document, name: string): Element[] {
  return Array.prototype.slice.call(el.getElementsByTagNameNS('*', name)) as Element[];
}

// AdaptationSet-level attributes are inherited by their Representations, so read
// the set first and let the first Representation override it.
function attr(set: Element, rep: Element | null, name: string): string {
  return rep?.getAttribute(name) || set.getAttribute(name) || '';
}

function descriptorValue(set: Element, names: readonly string[], scheme: string): string {
  for (const name of names) {
    for (const el of children(set, name)) {
      if ((el.getAttribute('schemeIdUri') || '').toLowerCase() === scheme) {
        return el.getAttribute('value') || '';
      }
    }
  }
  return '';
}

function firstBaseUrl(el: Element): string {
  return (children(el, 'BaseURL')[0]?.textContent || '').trim();
}

function resolveUrl(value: string, base: string): string {
  if (!value) return base;
  try {
    return new URL(value, base || undefined).href;
  } catch {
    return value;
  }
}

function resolvedBaseUrl(
  manifestUrl: string,
  root: Element,
  period: Element,
  set: Element,
  rep: Element | null,
): { url: string; explicit: boolean } {
  let url = manifestUrl;
  let explicit = false;
  for (const scope of [root, period, set, rep]) {
    if (!scope) continue;
    const value = firstBaseUrl(scope);
    if (!value) continue;
    url = resolveUrl(value, url);
    explicit = true;
  }
  return { url, explicit };
}

function isoDurationSeconds(value: string): number {
  const match = value.match(
    /^P(?:(\d+(?:\.\d+)?)D)?(?:T(?:(\d+(?:\.\d+)?)H)?(?:(\d+(?:\.\d+)?)M)?(?:(\d+(?:\.\d+)?)S)?)?$/,
  );
  if (!match) return 0;
  return (parseFloat(match[1] || '0') * 86400)
    + (parseFloat(match[2] || '0') * 3600)
    + (parseFloat(match[3] || '0') * 60)
    + parseFloat(match[4] || '0');
}

function templateAttr(scopes: Element[], name: string): string {
  let value = '';
  for (const scope of scopes) {
    const template = children(scope, 'SegmentTemplate')[0];
    value = template?.getAttribute(name) || value;
  }
  return value;
}

function templateTimeline(scopes: Element[]): Element | null {
  let out: Element | null = null;
  for (const scope of scopes) {
    const template = children(scope, 'SegmentTemplate')[0];
    const timeline = template && children(template, 'SegmentTimeline')[0];
    if (timeline) out = timeline;
  }
  return out;
}

function segmentListElement(scopes: Element[]): Element | null {
  let out: Element | null = null;
  for (const scope of scopes) {
    const list = children(scope, 'SegmentList')[0];
    if (list) out = list;
  }
  return out;
}

function segmentListAttr(scopes: Element[], name: string): string {
  let value = '';
  for (const scope of scopes) {
    const list = children(scope, 'SegmentList')[0];
    value = list?.getAttribute(name) || value;
  }
  return value;
}

function segmentListTimeline(scopes: Element[]): Element | null {
  let out: Element | null = null;
  for (const scope of scopes) {
    const list = children(scope, 'SegmentList')[0];
    const timeline = list && children(list, 'SegmentTimeline')[0];
    if (timeline) out = timeline;
  }
  return out;
}

function fillTemplate(
  template: string,
  repId: string,
  bandwidth: string,
  number: number,
  time: number,
): string {
  const escapedDollar = '\u0000';
  const values: Record<string, string> = {
    RepresentationID: repId,
    Bandwidth: bandwidth,
    Number: String(number),
    Time: String(time),
  };
  return template
    .replace(/\$\$/g, escapedDollar)
    .replace(
      /\$(RepresentationID|Bandwidth|Number|Time)(?:%0(\d+)d)?\$/g,
      (_match, identifier: string, width: string | undefined) => {
        const raw = values[identifier];
        const size = width ? parseInt(width, 10) : 0;
        if (!size || raw.length >= size) return raw;
        return new Array(size - raw.length + 1).join('0') + raw;
      },
    )
    .replace(/\u0000/g, '$');
}

function timelineSegments(
  timeline: Element,
  media: string,
  baseUrl: string,
  repId: string,
  bandwidth: string,
  timescale: number,
  startNumber: number,
  periodStart: number,
  presentationTimeOffset: number,
  presentationTime: number | undefined,
  expansionEnd: number | null,
): DashSubtitleSegment[] {
  const entries = children(timeline, 'S');
  const out: DashSubtitleSegment[] = [];
  let time = 0;
  let number = startNumber;
  for (let i = 0; i < entries.length && out.length < 200; i++) {
    const entry = entries[i];
    const explicit = entry.getAttribute('t');
    if (explicit !== null) time = parseInt(explicit, 10) || 0;
    const duration = parseInt(entry.getAttribute('d') || '0', 10) || 0;
    if (!duration) continue;
    let repeat = parseInt(entry.getAttribute('r') || '0', 10) || 0;
    if (repeat < 0) {
      const nextTime = entries[i + 1]?.getAttribute('t');
      repeat = nextTime !== null && nextTime !== undefined
        ? Math.max(0, Math.ceil(((parseInt(nextTime, 10) || time) - time) / duration) - 1)
        : expansionEnd == null
          ? 0
          : Math.max(0, Math.ceil((expansionEnd - time) / duration) - 1);
    }
    const target = presentationTime === undefined
      ? null
      : presentationTimeOffset
        + Math.max(0, presentationTime - periodStart - 4) * timescale;
    let skip = target == null ? 0 : Math.floor((target - time) / duration);
    skip = Math.max(0, Math.min(repeat, skip));
    time += skip * duration;
    number += skip;
    for (let r = skip; r <= repeat && out.length < 200; r++) {
      out.push({
        url: resolveUrl(fillTemplate(media, repId, bandwidth, number, time), baseUrl),
        start: periodStart + (time - presentationTimeOffset) / timescale,
        duration: duration / timescale,
      });
      time += duration;
      number++;
    }
  }
  return out;
}

function durationSegments(
  root: Element,
  duration: number,
  media: string,
  baseUrl: string,
  repId: string,
  bandwidth: string,
  timescale: number,
  startNumber: number,
  periodStart: number,
  periodDuration: number,
  presentationTimeOffset: number,
  presentationTime: number | undefined,
): DashSubtitleSegment[] {
  if (!duration) return [];
  const seconds = duration / timescale;
  const dynamic = root.getAttribute('type') === 'dynamic';
  let first = 0;
  let count = 0;
  if (dynamic) {
    const availability = Date.parse(root.getAttribute('availabilityStartTime') || '');
    if (!Number.isFinite(availability)) return [];
    const now = Math.max(0, (Date.now() - availability) / 1000);
    const depth = isoDurationSeconds(root.getAttribute('timeShiftBufferDepth') || '') || 30;
    first = Math.max(0, Math.floor((now - depth - periodStart) / seconds));
    count = Math.min(200, Math.ceil(depth / seconds) + 2);
  } else {
    const total = periodDuration
      || Math.max(0, isoDurationSeconds(
        root.getAttribute('mediaPresentationDuration') || '',
      ) - periodStart);
    first = presentationTime === undefined
      ? 0
      : Math.max(0, Math.floor((presentationTime - periodStart - 4) / seconds));
    count = Math.min(200, Math.max(0, Math.ceil(total / seconds) - first));
  }
  const out: DashSubtitleSegment[] = [];
  for (let i = first; i < first + count; i++) {
    out.push({
      url: resolveUrl(
        fillTemplate(
          media,
          repId,
          bandwidth,
          startNumber + i,
          presentationTimeOffset + i * duration,
        ),
        baseUrl,
      ),
      start: periodStart + i * seconds,
      duration: seconds,
    });
  }
  return out;
}

function segmentListSegments(
  scopes: Element[],
  baseUrl: string,
  periodStart: number,
): DashSubtitleSegment[] {
  const list = segmentListElement(scopes);
  if (!list) return [];
  const urls = children(list, 'SegmentURL');
  if (!urls.length) return [];
  const timescale = parseInt(segmentListAttr(scopes, 'timescale') || '1', 10) || 1;
  const presentationTimeOffset = parseInt(
    segmentListAttr(scopes, 'presentationTimeOffset') || '0',
    10,
  ) || 0;
  const duration = parseInt(segmentListAttr(scopes, 'duration') || '0', 10) || 0;
  const timeline = segmentListTimeline(scopes);
  const timings: Array<{ start: number; duration: number }> = [];
  if (timeline) {
    let time = 0;
    for (const entry of children(timeline, 'S')) {
      const explicit = entry.getAttribute('t');
      if (explicit !== null) time = parseInt(explicit, 10) || 0;
      const d = parseInt(entry.getAttribute('d') || '0', 10) || 0;
      if (!d) continue;
      const rawRepeat = parseInt(entry.getAttribute('r') || '0', 10) || 0;
      const repeat = rawRepeat < 0
        ? Math.max(0, urls.length - timings.length - 1)
        : rawRepeat;
      for (let i = 0; i <= repeat && timings.length < urls.length; i++) {
        timings.push({
          start: periodStart + (time - presentationTimeOffset) / timescale,
          duration: d / timescale,
        });
        time += d;
      }
    }
  }
  return urls.map((segment, index) => {
    const timing = timings[index];
    const media = segment.getAttribute('media') || '';
    const range = segment.getAttribute('mediaRange') || '';
    return {
      url: media ? resolveUrl(media, baseUrl) : '',
      start: timing?.start
        ?? periodStart + (index * duration - presentationTimeOffset) / timescale,
      duration: timing?.duration ?? duration / timescale,
      ...(range ? { range } : {}),
    };
  }).filter(segment => !!segment.url);
}

// The segments a SegmentList or SegmentTemplate addresses (from about
// `presentationTime` on, when given), or null when the set has neither.
function addressedSegments(
  root: Element,
  period: Element,
  set: Element,
  rep: Element | null,
  manifestUrl: string,
  presentationTime: number | undefined,
): { segments: DashSubtitleSegment[]; refresh: boolean } | null {
  const base = resolvedBaseUrl(manifestUrl, root, period, set, rep);
  const scopes = [period, set].concat(rep ? [rep] : []);
  const periodStart = isoDurationSeconds(period.getAttribute('start') || '');
  const periodDuration = isoDurationSeconds(period.getAttribute('duration') || '');
  const dynamic = root.getAttribute('type') === 'dynamic';
  const listed = segmentListSegments(scopes, base.url, periodStart);
  if (listed.length) return { segments: listed, refresh: dynamic };
  const media = templateAttr(scopes, 'media');
  if (media) {
    const timescale = parseInt(templateAttr(scopes, 'timescale') || '1', 10) || 1;
    const startNumber = parseInt(templateAttr(scopes, 'startNumber') || '1', 10) || 1;
    const presentationTimeOffset = parseInt(
      templateAttr(scopes, 'presentationTimeOffset') || '0',
      10,
    ) || 0;
    const repId = rep?.getAttribute('id') || '';
    const bandwidth = rep?.getAttribute('bandwidth') || '';
    const presentationDuration = periodDuration || Math.max(
      0,
      isoDurationSeconds(root.getAttribute('mediaPresentationDuration') || '')
        - periodStart,
    );
    const presentationEnd = dynamic
      ? (() => {
          const availability = Date.parse(root.getAttribute('availabilityStartTime') || '');
          return Number.isFinite(availability)
            ? presentationTimeOffset
              + Math.max(0, (Date.now() - availability) / 1000 - periodStart + 10)
              * timescale
            : null;
        })()
      : presentationDuration
        ? presentationTimeOffset + presentationDuration * timescale
        : null;
    const timelineElement = templateTimeline(scopes);
    const timeline = timelineElement ? timelineSegments(
      timelineElement,
      media,
      base.url,
      repId,
      bandwidth,
      timescale,
      startNumber,
      periodStart,
      presentationTimeOffset,
      presentationTime,
      presentationEnd,
    ) : [];
    if (timeline.length) {
      // A last S that repeats to the next one (r < 0) runs to now on every
      // parse, but only when "now" is known from availabilityStartTime.
      const last = timelineElement ? children(timelineElement, 'S').pop() : undefined;
      const openEnded = presentationEnd !== null
        && (parseInt(last?.getAttribute('r') || '0', 10) || 0) < 0;
      return { segments: timeline, refresh: dynamic && !openEnded };
    }
    const segments = durationSegments(
      root,
      parseInt(templateAttr(scopes, 'duration') || '0', 10) || 0,
      media,
      base.url,
      repId,
      bandwidth,
      timescale,
      startNumber,
      periodStart,
      periodDuration,
      presentationTimeOffset,
      presentationTime,
    );
    return { segments, refresh: false };
  }
  return null;
}

const THUMBNAIL_TILE_SCHEMES = [
  'http://dashif.org/guidelines/thumbnail_tile',
  'http://dashif.org/thumbnail_tile', // the short form some packagers emit
];

const thumbnailTile = (el: Element): string => {
  for (const scheme of THUMBNAIL_TILE_SCHEMES) {
    const value = descriptorValue(el, ['EssentialProperty', 'SupplementalProperty'], scheme);
    if (value) return value;
  }
  return '';
};

/** A DASH-IF thumbnail track: an image AdaptationSet whose segments are sprite
 *  sheets of `cols`×`rows` equal tiles, laid out row-major. */
export interface MpdImageTrack {
  cols: number;
  rows: number;
  width: number;   // the whole sheet, in pixels
  height: number;
  /** Sheets from just before `time` (media seconds) on. */
  sheetsAt(time: number): DashSubtitleSegment[];
}

// Picks the representation whose single tile is closest to `tileWidth`.
export function parseMpdImageTrack(
  xml: string,
  manifestUrl: string,
  tileWidth: number,
): MpdImageTrack | null {
  if (!xml) return null;
  let doc: Document;
  try {
    doc = new DOMParser().parseFromString(xml, 'application/xml');
  } catch {
    return null;
  }
  const root = doc.documentElement;
  if (!root || root.localName !== 'MPD' || descendants(doc, 'parsererror').length) return null;
  const period = descendants(root, 'Period')[0];
  if (!period) return null;
  let best: { set: Element; rep: Element; cols: number; rows: number;
    width: number; height: number; score: number } | null = null;
  for (const set of children(period, 'AdaptationSet')) {
    const setImage = set.getAttribute('contentType') === 'image'
      || (set.getAttribute('mimeType') || '').toLowerCase().indexOf('image/') === 0;
    for (const rep of children(set, 'Representation')) {
      const mime = attr(set, rep, 'mimeType').toLowerCase();
      if (!setImage && mime.indexOf('image/') !== 0) continue;
      const tile = (thumbnailTile(rep) || thumbnailTile(set) || '1x1').match(/^(\d+)x(\d+)$/i);
      const cols = tile ? parseInt(tile[1], 10) : 0;
      const rows = tile ? parseInt(tile[2], 10) : 0;
      const width = parseInt(attr(set, rep, 'width'), 10) || 0;
      const height = parseInt(attr(set, rep, 'height'), 10) || 0;
      if (!cols || !rows || !width || !height) continue;
      const score = Math.abs(width / cols - tileWidth);
      if (!best || score < best.score) best = { set, rep, cols, rows, width, height, score };
    }
  }
  if (!best) return null;
  const pick = best;
  return {
    cols: pick.cols,
    rows: pick.rows,
    width: pick.width,
    height: pick.height,
    sheetsAt: time => addressedSegments(root, period, pick.set, pick.rep, manifestUrl, time)?.segments ?? [],
  };
}
