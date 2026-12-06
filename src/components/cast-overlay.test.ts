// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Focus, Tier } from '../navigation/focus-scope';
import { FocusRing } from '../navigation/focus-ring';
import type { TmdbCastMember } from '../services/tmdb';
import { CastOverlay } from './cast-overlay';

const member = (id: number, name: string, character = '', photo = ''): TmdbCastMember => ({
  id, name, character, photo,
});

describe('CastOverlay', () => {
  beforeEach(() => {
    document.body.innerHTML = '';
    FocusRing.uninstall();
    Focus.uninstall();
    FocusRing.install(() => {
      const owner = Focus.owner();
      return { root: owner?.root() ?? null, modal: owner?.modal, id: owner?.id };
    });
    Element.prototype.scrollIntoView = vi.fn();
  });

  afterEach(() => {
    FocusRing.uninstall();
    Focus.uninstall();
    document.body.innerHTML = '';
  });

  it('shows cast cards with photos and initials fallback, and restores focus on Back', () => {
    const baseRoot = document.createElement('div');
    baseRoot.innerHTML = '<button data-focusable data-key="cast">Cast</button>';
    document.body.appendChild(baseRoot);
    const baseScope = Focus.register({
      id: 'base',
      root: baseRoot,
      defaultKey: () => 'cast',
    });
    Focus.setBase(() => baseScope);
    baseScope.focus('cast', 'key');
    Focus.flush();

    const overlay = new CastOverlay('overlay.test.cast');
    overlay.show('Alpha Movie', [
      member(1, 'Actor One', 'Role One', 'https://image.tmdb.org/t/p/w185/p1.jpg'),
      member(2, 'Actor Two', 'Role Two', ''),
      member(3, '<script>alert(1)</script>', '<b>Villain</b>', ''),
    ]);

    expect(overlay.visible).toBe(true);
    expect(Focus.owner()?.id).toBe('overlay.test.cast');
    expect(Focus.owner()?.tier).toBe(Tier.prompt);

    const dialog = document.querySelector('.cast-overlay-dialog')!;
    expect(dialog.querySelector('.cast-overlay-title')?.textContent).toBe('Cast');
    expect(dialog.querySelector('.cast-overlay-subtitle')?.textContent).toBe('Alpha Movie');

    const cards = dialog.querySelectorAll('.cast-card');
    expect(cards).toHaveLength(3);
    expect(cards[0].querySelector('img')?.getAttribute('src')).toBe('https://image.tmdb.org/t/p/w185/p1.jpg');
    expect(cards[0].classList.contains('focused')).toBe(true);
    expect(cards[1].querySelector('img')).toBeNull();
    expect(cards[1].querySelector('.cast-photo-fallback')?.textContent).toBe('A');
    // Untrusted actor and character names are escaped via html.
    expect(cards[2].querySelector('script')).toBeNull();
    expect(cards[2].querySelector('.cast-card-name')?.textContent).toBe('<script>alert(1)</script>');
    expect(cards[2].querySelector('.cast-card-role')?.textContent).toBe('<b>Villain</b>');

    // Only one focus ring exists across the whole document while the modal is open.
    expect(document.querySelectorAll('.focused')).toHaveLength(1);

    overlay.handleAction('back');
    Focus.flush();
    expect(overlay.visible).toBe(false);
    expect(Focus.owner()).toBe(baseScope);
    expect(baseRoot.querySelector('[data-key="cast"]')?.classList.contains('focused')).toBe(true);
  });

  it('closes when clicking the scrim but stays open when clicking inside the dialog', () => {
    const overlay = new CastOverlay('overlay.test.scrim');
    overlay.show('Alpha', [member(1, 'Actor One')]);
    expect(overlay.visible).toBe(true);

    document.querySelector<HTMLElement>('.cast-card')!.click();
    expect(overlay.visible).toBe(true);

    document.querySelector<HTMLElement>('.cast-overlay')!.click();
    expect(overlay.visible).toBe(false);
  });

  it('lights a hovered card and conceals the ring on unhover', () => {
    const overlay = new CastOverlay('overlay.test.hover');
    overlay.show('Alpha', [member(1, 'Actor One'), member(2, 'Actor Two')]);

    const second = document.querySelectorAll<HTMLElement>('.cast-card')[1];
    second.dispatchEvent(new CustomEvent('nav:hover', { bubbles: true }));
    Focus.flush();
    expect(second.classList.contains('focused')).toBe(true);

    second.dispatchEvent(new CustomEvent('nav:unhover', { bubbles: true }));
    Focus.flush();
    expect(document.querySelector('.cast-overlay .focused')).toBeNull();
  });

  it('ignores show() when cast is empty', () => {
    const overlay = new CastOverlay('overlay.test.empty');
    overlay.show('Alpha', []);
    expect(overlay.visible).toBe(false);
  });

  it('calls onClose on Back and scrim click, but not on programmatic hide()', () => {
    const overlay = new CastOverlay('overlay.test.close');
    const onClose = vi.fn();

    overlay.show('Alpha', [member(1, 'Actor One')], onClose);
    overlay.handleAction('back');
    expect(onClose).toHaveBeenCalledTimes(1);

    overlay.show('Alpha', [member(1, 'Actor One')], onClose);
    document.querySelector<HTMLElement>('.cast-overlay')!.click();
    expect(onClose).toHaveBeenCalledTimes(2);

    overlay.show('Alpha', [member(1, 'Actor One')], onClose);
    overlay.hide();
    expect(onClose).toHaveBeenCalledTimes(2);
  });

  it('clamps grid Left/Right to the current row and Down to the last card of a partial row', () => {
    const overlay = new CastOverlay('overlay.test.grid');
    const ten = Array.from({ length: 10 }, (_, i) => member(i + 1, `Actor ${i + 1}`));
    overlay.show('Alpha', ten);
    const focusedKey = () => document.querySelector('.cast-card.focused')?.getAttribute('data-key');

    // Row 1 has indices 0..5, Row 2 has 6..9 (DEFAULT_COLUMNS = 6 in unlaid-out jsdom).
    overlay.handleAction('left');
    expect(focusedKey()).toBe('cast:1');

    // Move to index 5 (row 1, col 5), then Down -> clamps to index 9 (last card of partial row 2).
    for (let i = 0; i < 5; i++) overlay.handleAction('right');
    expect(focusedKey()).toBe('cast:6');
    overlay.handleAction('right');
    expect(focusedKey()).toBe('cast:6');

    overlay.handleAction('down');
    expect(focusedKey()).toBe('cast:10');
    // Right at end of partial final row must NOT jump diagonally up to row 1.
    overlay.handleAction('right');
    expect(focusedKey()).toBe('cast:10');

    // Left to start of row 2 (index 6), then Left again stays on index 6.
    for (let i = 0; i < 4; i++) overlay.handleAction('left');
    expect(focusedKey()).toBe('cast:7');
    overlay.handleAction('up');
    expect(focusedKey()).toBe('cast:1');
  });

  it('keeps a 16px reveal gutter on scroll and resets scrollTop instantly when reopened', () => {
    const overlay = new CastOverlay('overlay.test.scroll');
    const eighteen = Array.from({ length: 18 }, (_, i) => member(i + 1, `Actor ${i + 1}`));
    overlay.show('Alpha', eighteen);

    const grid = document.querySelector<HTMLElement>('.cast-overlay-grid')!;
    let scrollTop = 0;
    Object.defineProperty(grid, 'scrollTop', {
      configurable: true,
      get: () => scrollTop,
      set: (v: number) => { scrollTop = v; },
    });
    Object.defineProperty(grid, 'clientHeight', { configurable: true, value: 400 });
    Object.defineProperty(grid, 'scrollHeight', { configurable: true, value: 1100 });
    grid.getBoundingClientRect = () => ({ top: 100, bottom: 500, left: 0, right: 1400, width: 1400, height: 400, x: 0, y: 100, toJSON: () => ({}) } as DOMRect);

    const cards = Array.from(grid.querySelectorAll<HTMLElement>('.cast-card'));
    cards.forEach((card, i) => {
      const row = Math.floor(i / 6);
      Object.defineProperty(card, 'offsetTop', { configurable: true, value: 16 + row * 340 });
      card.getBoundingClientRect = () => {
        const top = 100 + 16 + row * 340 - scrollTop;
        return { top, bottom: top + 320, left: 0, right: 208, width: 208, height: 320, x: 0, y: top, toJSON: () => ({}) } as DOMRect;
      };
    });

    // Moving down to row 2 scrolls past card bottom + 16px gutter.
    overlay.handleAction('down');
    expect(scrollTop).toBe(16 + 340 + 320 + 16 - 400);

    // Moving back up to row 0 snaps cleanly to 0 (no top clip).
    overlay.handleAction('up');
    expect(scrollTop).toBe(0);

    // Reopening from a scrolled position resets scrollTop to 0 synchronously.
    scrollTop = 500;
    overlay.hide();
    overlay.show('Alpha', eighteen);
    expect(scrollTop).toBe(0);
  });
});
