// @vitest-environment node
import { describe, it, expect } from 'vitest';
import type { AudioTrackOption, SubtitleTrackOption } from '../types';
import { resolutionBadge, hdrLabel, hdrFromTransfer, frameRateLabel, codecName, audioSummary, subtitleSummary } from './stream-info';

const a = (over: Partial<AudioTrackOption>): AudioTrackOption => ({ index: 0, label: '', active: false, ...over });
const s = (over: Partial<SubtitleTrackOption>): SubtitleTrackOption => ({ index: 0, label: '', active: false, ...over });

describe('resolutionBadge', () => {
  it('tiers by height', () => {
    expect(resolutionBadge(2160)).toEqual({ label: '4K', tier: 'uhd' });
    expect(resolutionBadge(1080)).toEqual({ label: '1080p', tier: 'fhd' });
    expect(resolutionBadge(1088)).toEqual({ label: '1080p', tier: 'fhd' });
    expect(resolutionBadge(720)).toEqual({ label: '720p', tier: 'hd' });
    expect(resolutionBadge(576)).toEqual({ label: 'SD', tier: 'sd' });
  });
  it('returns null for unknown height', () => {
    expect(resolutionBadge(0)).toBeNull();
  });
});

describe('hdrLabel', () => {
  it('maps VIDEO-RANGE to an HDR label', () => {
    expect(hdrLabel('PQ')).toBe('HDR');
    expect(hdrLabel('HLG')).toBe('HLG');
    expect(hdrLabel('pq')).toBe('HDR');
  });
  it('returns "" for SDR or unknown', () => {
    expect(hdrLabel('SDR')).toBe('');
    expect(hdrLabel('')).toBe('');
  });
});

describe('hdrFromTransfer', () => {
  it('maps CICP transfer codes to a VIDEO-RANGE token', () => {
    expect(hdrFromTransfer(16)).toBe('PQ'); // SMPTE ST 2084
    expect(hdrFromTransfer(18)).toBe('HLG'); // ARIB STD-B67
  });
  it('returns "" for SDR or unknown transfer codes', () => {
    expect(hdrFromTransfer(1)).toBe('');
    expect(hdrFromTransfer(0)).toBe('');
  });
});

describe('frameRateLabel', () => {
  it('rounds to the nearest whole frame rate', () => {
    expect(frameRateLabel(60)).toBe('60');
    expect(frameRateLabel(59.94)).toBe('60');
    expect(frameRateLabel(23.976)).toBe('24');
  });
  it('returns "" for absent/zero', () => {
    expect(frameRateLabel(0)).toBe('');
  });
});

describe('codecName', () => {
  it('maps known codecs and strips the profile', () => {
    expect(codecName('avc1.640028')).toBe('H.264');
    expect(codecName('hvc1.1.6.L150')).toBe('HEVC');
    expect(codecName('mp4a.40.2')).toBe('AAC');
    expect(codecName('ac-3')).toBe('Dolby Digital');
    expect(codecName('ec-3')).toBe('Dolby Digital+');
    expect(codecName('av01.0.05M')).toBe('AV1');
    expect(codecName('vp9')).toBe('VP9');
    expect(codecName('mlpa')).toBe('Dolby TrueHD');
    expect(codecName('mp4v.20.9')).toBe('MPEG-4');
    expect(codecName('dvh1.08.07')).toBe('Dolby Vision');
    expect(codecName('dvav.09.06')).toBe('Dolby Vision');
    expect(codecName('dva1.09.06')).toBe('Dolby Vision');
    expect(codecName('dav1.10.09')).toBe('Dolby Vision');
    expect(codecName('dvc1.20.09')).toBe('Dolby Vision');
    expect(codecName('vvc1.1.L153')).toBe('VVC');
  });
  it('returns "" for empty or unknown', () => {
    expect(codecName('')).toBe('');
    expect(codecName('weird1')).toBe('');
  });
});

describe('audioSummary', () => {
  it('shows the active label, with a count when more than one', () => {
    expect(audioSummary([])).toBe('');
    expect(audioSummary([a({ label: 'Track 1', active: true })])).toBe('Track 1');
    expect(audioSummary([a({ label: 'Track 1' }), a({ index: 1, label: 'Track 2', active: true })])).toBe('Track 2 (2)');
  });
  it('falls back to the first track when none is flagged active', () => {
    expect(audioSummary([a({ label: 'Track 1' })])).toBe('Track 1');
    expect(audioSummary([a({ label: 'Track 1' }), a({ index: 1, label: 'Track 2' })])).toBe('Track 1 (2)');
  });
});

describe('subtitleSummary', () => {
  it('shows active label, Off when none active, "" when no tracks', () => {
    expect(subtitleSummary([])).toBe('');
    expect(subtitleSummary([s({ label: 'Track 1' })])).toBe('Off');
    expect(subtitleSummary([s({ label: 'Track 1', active: true })])).toBe('Track 1');
    expect(subtitleSummary([s({ label: 'Track 1', active: true }), s({ index: 1, label: 'Track 2' })])).toBe('Track 1 (2)');
  });
});
