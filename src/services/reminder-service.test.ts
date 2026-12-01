// @vitest-environment jsdom
import { describe, it, expect, beforeEach, vi } from 'vitest';

const { state, playlistMock } = vi.hoisted(() => {
  const state = {
    channels: [] as Array<{ url: string; name: string }>,
    concealed: [] as Array<{ url: string; name: string }>,
    complete: true,
    failed: [] as string[],
  };
  return { state, playlistMock: {
    get channels() { return state.channels; },
    get complete() { return state.complete; },
    hasFailedSource: (ids: readonly string[]) => ids.some(id => state.failed.includes(id)),
    getUnconcealedChannels: () => [...state.channels, ...state.concealed],
  } };
});
vi.mock('./playlist-service', () => ({ PlaylistService: playlistMock }));
vi.mock('../utils/channel', async importOriginal => {
  const actual = await importOriginal<typeof import('../utils/channel')>();
  return { ...actual, channelKey: vi.fn(actual.channelKey) };
});

import { ReminderService } from './reminder-service';
import { StorageService } from './storage-service';
import { channelKey, legacyChannelKey } from '../utils/channel';

const chan = (url: string, name: string, playlistIds: string[] = []) => ({
  id: '', name, logo: '', group: '', url, extras: null,
  playlistIds, catchup: '', catchupSource: '', catchupDays: 0,
});

const keyA = channelKey(chan('http://host/a', 'A') as never);

beforeEach(() => {
  localStorage.clear();
  state.channels = [chan('http://host/a', 'A'), chan('http://host/b', 'B')] as never[];
  state.concealed = [];
  state.complete = true;
  state.failed = [];
});

const rem = (over = {}) => ({ channelKey: keyA, channelName: 'A', title: 'Alpha', startMs: 1000, stopMs: 2000, ...over });

describe('ReminderService store', () => {
  it('adds, detects, and removes a reminder idempotently', () => {
    expect(ReminderService.has(keyA, 1000)).toBe(false);
    ReminderService.add(rem());
    ReminderService.add(rem()); // duplicate ignored
    expect(ReminderService.list()).toHaveLength(1);
    expect(ReminderService.has(keyA, 1000)).toBe(true);
    ReminderService.remove(keyA, 1000);
    expect(ReminderService.has(keyA, 1000)).toBe(false);
  });

  it('resolves a channelKey to its playlist index (-1 if gone)', () => {
    expect(ReminderService.resolveChannelIndex(keyA)).toBe(0);
    expect(ReminderService.resolveChannelIndex('nope')).toBe(-1);
  });

  it('indexes a channel list once across lookups', () => {
    const many = Array.from({ length: 50 }, (_, i) => chan(`http://host/${String(i)}`, `C${String(i)}`));
    state.channels = many as never[];
    const target = channelKey(many[49] as never);
    vi.mocked(channelKey).mockClear();

    for (let i = 0; i < 20; i++) expect(ReminderService.resolveChannelIndex(target)).toBe(49);
    expect(vi.mocked(channelKey).mock.calls.length).toBeLessThanOrEqual(many.length);

    state.channels = many.slice(1) as never[];
    expect(ReminderService.resolveChannelIndex(target)).toBe(48);
  });

  it('resolves only unambiguous legacy channel keys', () => {
    const legacy = legacyChannelKey(chan('http://host/a?id=1', 'A') as never);
    state.channels = [chan('http://host/a?id=1', 'A')] as never[];
    expect(ReminderService.resolveChannelIndex(legacy)).toBe(0);

    state.channels = [...state.channels, chan('http://host/a?id=2', 'B')] as never[];
    expect(ReminderService.resolveChannelIndex(legacy)).toBe(-1);
  });

  it('detects and removes the correct legacy reminder after query keys diverge', () => {
    const first = chan('http://host/a?id=1', 'A');
    const second = chan('http://host/a?id=2', 'B');
    state.channels = [first, second] as never[];
    const oldKey = legacyChannelKey(first as never);
    ReminderService.add(rem({ channelKey: oldKey, channelName: 'A', startMs: 5000 }));

    expect(ReminderService.has(channelKey(first as never), 5000)).toBe(true);
    expect(ReminderService.has(channelKey(second as never), 5000)).toBe(false);

    ReminderService.remove(channelKey(first as never), 5000);
    expect(ReminderService.list()).toEqual([]);
  });

  it('dueNow returns only on-air, unanswered, resolvable reminders', () => {
    ReminderService.add(rem({ startMs: 1000, stopMs: 3000 }));
    expect(ReminderService.dueNow(500)).toHaveLength(0);   // before start
    expect(ReminderService.dueNow(4000)).toHaveLength(0);  // after stop
    expect(ReminderService.dueNow(2000)).toHaveLength(1);  // on air
    ReminderService.markAnswered(keyA, 1000);
    expect(ReminderService.dueNow(2000)).toHaveLength(0);  // answered
  });

  it('prune drops ended reminders and vanished channels', () => {
    ReminderService.add(rem({ startMs: 1000, stopMs: 2000 }));
    ReminderService.add({ channelKey: 'gone', channelName: 'X', title: 'T', startMs: 1000, stopMs: 9000 });
    ReminderService.prune(5000); // first ended, second channel gone
    expect(ReminderService.list()).toHaveLength(0);
  });

  it('keeps a reminder whose channel has not loaded yet', () => {
    ReminderService.add(rem({ startMs: 6000, stopMs: 9000 }));
    state.channels = [];
    state.complete = false;

    ReminderService.prune(5000);

    expect(ReminderService.list()).toHaveLength(1);
  });

  it('keeps reminders for channels concealed by parental controls', () => {
    ReminderService.add(rem({ startMs: 6000, stopMs: 9000 }));
    state.concealed = state.channels.filter(ch => ch.name === 'A');
    state.channels = state.channels.filter(ch => ch.name !== 'A');

    ReminderService.prune(5000);

    expect(ReminderService.list()).toHaveLength(1);
    expect(ReminderService.listManageable(5000)).toHaveLength(0);
  });

  it('still prompts for an on-air reminder whose channel is concealed', () => {
    ReminderService.add(rem({ startMs: 1000, stopMs: 3000 }));
    state.concealed = state.channels.filter(ch => ch.name === 'A');
    state.channels = state.channels.filter(ch => ch.name !== 'A');

    expect(ReminderService.dueNow(2000).map(r => r.channelKey)).toEqual([keyA]);
    expect(ReminderService.concealedChannel(keyA)?.name).toBe('A');
  });

  it('lists manageable reminders in start order and excludes dormant ones', () => {
    StorageService.setPlaylists([
      { id: 'p1', name: 'P1', url: 'http://host/p1', enabled: false },
    ]);
    ReminderService.add(rem({ title: 'Bravo', startMs: 6000, stopMs: 9000 }));
    ReminderService.add(rem({ title: 'Alpha', startMs: 5000, stopMs: 8000 }));
    ReminderService.add(rem({
      channelKey: 'gone',
      playlistIds: ['p1'],
      startMs: 4000,
      stopMs: 7000,
    }));

    expect(ReminderService.listManageable(4500).map(r => r.title))
      .toEqual(['Alpha', 'Bravo']);
    expect(ReminderService.list()).toHaveLength(3);
  });

  it('keeps a reminder dormant while all of its sources are disabled', () => {
    StorageService.setPlaylists([
      { id: 'p1', name: 'P1', url: 'http://host/p1', enabled: false },
    ]);
    ReminderService.add(rem({
      channelKey: 'gone',
      playlistIds: ['p1'],
      startMs: 6000,
      stopMs: 9000,
    }));
    state.channels = [];

    ReminderService.prune(5000);
    expect(ReminderService.list()).toHaveLength(1);

    StorageService.setPlaylists([{ id: 'p1', name: 'P1', url: 'http://host/p1' }]);
    ReminderService.prune(5000);
    expect(ReminderService.list()).toHaveLength(0);
  });

  it('keeps a reminder while all of its sources failed to load', () => {
    StorageService.setPlaylists([{ id: 'p1', name: 'P1', url: 'http://host/p1' }]);
    ReminderService.add(rem({
      channelKey: 'gone',
      playlistIds: ['p1'],
      startMs: 6000,
      stopMs: 9000,
    }));
    state.channels = [];
    state.failed = ['p1'];

    ReminderService.prune(5000);
    expect(ReminderService.list()).toHaveLength(1);

    state.failed = [];
    ReminderService.prune(5000);
    expect(ReminderService.list()).toHaveLength(0);
  });

  it('backfills legacy reminder source ids before a source is disabled', () => {
    state.channels = [chan('http://host/a', 'A', ['p1'])] as never[];
    ReminderService.add(rem());

    ReminderService.backfillSourceIds();

    expect(ReminderService.list()[0].playlistIds).toEqual(['p1']);
  });

  it('migrates reminder times when an EPG offset changes', () => {
    ReminderService.add(rem({
      startMs: 5_000_000,
      stopMs: 6_000_000,
      epgSourceUrl: 'http://host/epg.xml',
    }));

    ReminderService.migrateEpgOffsets(
      {},
      { 'http://host/epg.xml': 30 },
      {},
      1000,
    );

    expect(ReminderService.list()[0]).toMatchObject({
      startMs: 6_800_000,
      stopMs: 7_800_000,
      epgSourceUrl: 'http://host/epg.xml',
    });
  });

  it('migrates legacy reminders using their channel source', () => {
    ReminderService.add(rem({ startMs: 5_000_000, stopMs: 6_000_000 }));

    ReminderService.migrateEpgOffsets(
      { 'http://host/epg.xml': 15 },
      {},
      { [keyA]: 'http://host/epg.xml' },
      1000,
    );

    expect(ReminderService.list()[0].startMs).toBe(4_100_000);
  });

  it('deduplicates reminders that migrate to the same timestamp', () => {
    ReminderService.add(rem({
      title: 'Alpha',
      startMs: 1_000,
      stopMs: 2_000,
      answered: true,
      epgSourceUrl: 'http://host/a.xml',
    }));
    ReminderService.add(rem({
      title: 'Bravo',
      startMs: 3_601_000,
      stopMs: 3_602_000,
      epgSourceUrl: 'http://host/b.xml',
    }));

    ReminderService.migrateEpgOffsets(
      {},
      { 'http://host/a.xml': 60 },
      {},
      0,
    );

    expect(ReminderService.list()).toEqual([
      expect.objectContaining({
        title: 'Bravo',
        startMs: 3_601_000,
      }),
    ]);
    expect(ReminderService.list()[0].answered).toBeUndefined();
  });
});

describe('ReminderService launch params', () => {
  it('resolves reminderChannelKey from a JSON string (cold launch)', () => {
    expect(ReminderService.resolveLaunchChannel(JSON.stringify({ reminderChannelKey: keyA }))).toBe(0);
  });

  it('resolves reminderChannelKey from an object (relaunch detail)', () => {
    expect(ReminderService.resolveLaunchChannel({ reminderChannelKey: keyA })).toBe(0);
  });

  it('returns -1 for missing, unresolvable, or malformed params', () => {
    expect(ReminderService.resolveLaunchChannel(undefined)).toBe(-1);
    expect(ReminderService.resolveLaunchChannel('not json')).toBe(-1);
    expect(ReminderService.resolveLaunchChannel({})).toBe(-1);
    expect(ReminderService.resolveLaunchChannel({ reminderChannelKey: 'gone' })).toBe(-1);
    expect(ReminderService.resolveLaunchChannel({ reminderChannelKey: 42 })).toBe(-1);
  });
});
