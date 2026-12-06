import type { Action } from '../types';
import type { TmdbCastMember } from '../services/tmdb';
import { CONFIG } from '../config';
import { Focus, Tier, type FocusScope, type Via } from '../navigation/focus-scope';
import { firstLetter } from '../utils/avatar';
import { html, withInstantScroll } from '../utils/dom';
import { morph } from '../utils/morph';
import { t } from '../i18n';

const DEFAULT_COLUMNS = 6;
// Leaves room for the focused card's upward scale/glow and downward caption shift.
const SCROLL_GUTTER = 16;

export class CastOverlay {
  private el: HTMLElement | null = null;
  private scope: FocusScope | null = null;
  private title = '';
  private cast: TmdbCastMember[] = [];
  private focusIndex = 0;
  private onClose: (() => void) | null = null;
  private lastRevealAt = 0;
  private lastRevealKey: string | null = null;

  constructor(private readonly id: string) {}

  get visible(): boolean {
    return this.el !== null && !this.el.classList.contains('hidden');
  }

  show(title: string, cast: TmdbCastMember[], onClose?: () => void): void {
    if (!cast.length) return;
    if (!this.el) {
      this.el = document.createElement('div');
      this.el.className = 'cast-overlay hidden';
      this.el.setAttribute('data-self-activate', '');
      this.scope = Focus.register({
        id: this.id,
        root: () => this.el,
        restrict: 'self-only',
        tier: Tier.prompt,
        concealOnLeave: true,
        onAction: (action) => this.handleAction(action),
        defaultKey: () => this.keyAt(this.focusIndex),
        reveal: (key) => this.revealCard(key),
      });
      this.bindEvents();
    }
    this.title = title;
    this.cast = cast;
    this.focusIndex = 0;
    this.onClose = onClose ?? null;
    this.lastRevealAt = 0;
    this.lastRevealKey = null;
    document.body.appendChild(this.el);
    this.el.classList.remove('hidden');
    this.render();
    const grid = this.el.querySelector<HTMLElement>('.cast-overlay-grid');
    if (grid) withInstantScroll([grid], () => { grid.scrollTop = 0; });
    Focus.push(this.scope!);
    this.moveTo(0, 'key');
  }

  hide(): void {
    if (!this.visible) return;
    this.el?.classList.add('hidden');
    this.cast = [];
    this.title = '';
    this.focusIndex = 0;
    this.onClose = null;
    if (this.scope) Focus.pop(this.scope);
  }

  handleAction(action: Action): void {
    if (!this.visible) return;
    if (action === 'back') {
      this.dismiss();
      return;
    }
    if (action !== 'up' && action !== 'down' && action !== 'left' && action !== 'right') return;
    if (this.scope?.concealed) {
      this.moveTo(this.focusIndex, 'key');
      return;
    }
    const count = this.cast.length;
    if (!count) return;
    const cols = this.columnsPerRow();
    const row = Math.floor(this.focusIndex / cols);
    const col = this.focusIndex % cols;
    const lastRow = Math.floor((count - 1) / cols);
    let next = this.focusIndex;
    if (action === 'left') {
      if (col > 0) next = this.focusIndex - 1;
    } else if (action === 'right') {
      if (col + 1 < cols && this.focusIndex + 1 < count) next = this.focusIndex + 1;
    } else if (action === 'up') {
      if (row > 0) next = this.focusIndex - cols;
    } else if (action === 'down') {
      if (row < lastRow) next = Math.min(this.focusIndex + cols, count - 1);
    }
    if (next !== this.focusIndex) this.moveTo(next, 'key');
  }

  private dismiss(): void {
    const onClose = this.onClose;
    this.hide();
    onClose?.();
  }

  private keyAt(index: number): string | null {
    const member = this.cast[index];
    return member ? `cast:${member.id}` : null;
  }

  private moveTo(index: number, via: Via): void {
    if (index < 0 || index >= this.cast.length) return;
    this.focusIndex = index;
    this.scope?.focus(this.keyAt(index), via);
    Focus.flush();
  }

  private columnsPerRow(): number {
    if (!this.el || this.cast.length < 2) return 1;
    const cards = this.el.querySelectorAll<HTMLElement>('.cast-card');
    if (cards.length < 2) return 1;
    const firstTop = cards[0].offsetTop;
    let count = 0;
    for (let i = 0; i < cards.length; i++) {
      if (Math.abs(cards[i].offsetTop - firstTop) <= 2) count++;
      else break;
    }
    // Unlaid-out test DOM (all offsetTop === 0) falls back to the 6-column grid.
    if (count === cards.length && firstTop === 0 && cards[0].getBoundingClientRect().width === 0) {
      return DEFAULT_COLUMNS;
    }
    return Math.max(1, count);
  }

  private revealCard(key: string): boolean | null {
    if (!this.el) return null;
    const grid = this.el.querySelector<HTMLElement>('.cast-overlay-grid');
    if (!grid || grid.scrollHeight <= grid.clientHeight) return null;
    const card = Array.from(grid.querySelectorAll<HTMLElement>('.cast-card'))
      .find((el) => el.dataset.key === key);
    if (!card) return null;

    const now = Date.now();
    const elapsed = now - this.lastRevealAt;
    const instant = this.lastRevealKey !== null && key !== this.lastRevealKey
      && elapsed >= 0 && elapsed <= CONFIG.NAVIGATION.FOCUS_REPEAT_WINDOW_MS;
    this.lastRevealKey = key;
    this.lastRevealAt = now;

    const gridBox = grid.getBoundingClientRect();
    const cardBox = card.getBoundingClientRect();
    const top = gridBox.top + grid.clientTop;
    const bottom = top + grid.clientHeight;
    let target = grid.scrollTop;
    if (this.focusIndex < this.columnsPerRow()) {
      target = 0;
    } else if (cardBox.top - SCROLL_GUTTER < top) {
      target = Math.max(0, grid.scrollTop + (cardBox.top - SCROLL_GUTTER - top));
    } else if (cardBox.bottom + SCROLL_GUTTER > bottom) {
      target = grid.scrollTop + (cardBox.bottom + SCROLL_GUTTER - bottom);
    }
    if (Math.abs(target - grid.scrollTop) < 1) return null;
    if (instant) withInstantScroll([grid], () => { grid.scrollTop = target; });
    else grid.scrollTop = target;
    return true;
  }

  private render(): void {
    if (!this.el) return;
    morph(this.el, html`
      <div class="cast-overlay-dialog" role="dialog" aria-modal="true"
           aria-label="${t('catalog.cast')}">
        <div class="cast-overlay-header">
          <h2 class="cast-overlay-title">${t('catalog.cast')}</h2>
          ${this.title ? html`<span class="cast-overlay-subtitle">${this.title}</span>` : ''}
        </div>
        <div class="cast-overlay-grid">
          <div class="cast-overlay-cards">
            ${this.cast.map((member, index) => html`
              <div class="cast-card" data-focusable data-key="cast:${member.id}" data-cast-index="${index}">
                <div class="cast-photo-wrap">
                  <span class="cast-photo-fallback" aria-hidden="true">${firstLetter(member.name)}</span>
                  ${member.photo ? html`<img class="cast-photo" src="${member.photo}" alt="" loading="lazy" onerror="this.style.display='none'">` : ''}
                </div>
                <div class="cast-card-name">${member.name}</div>
                ${member.character ? html`<div class="cast-card-role">${member.character}</div>` : ''}
              </div>
            `)}
          </div>
        </div>
      </div>
    `);
  }

  private bindEvents(): void {
    this.el!.addEventListener('nav:hover', (event: Event) => {
      const card = (event.target as HTMLElement).closest<HTMLElement>('.cast-card[data-focusable]');
      if (!card || !this.el?.contains(card)) return;
      const index = Number(card.dataset.castIndex);
      if (Number.isInteger(index) && index >= 0 && index < this.cast.length) {
        this.moveTo(index, 'pointer');
      }
    });

    this.el!.addEventListener('nav:unhover', (event: Event) => {
      const card = (event.target as HTMLElement).closest<HTMLElement>('.cast-card[data-focusable]');
      if (card && Number(card.dataset.castIndex) === this.focusIndex) this.scope?.conceal();
    });

    this.el!.addEventListener('click', (event: MouseEvent) => {
      const target = event.target as HTMLElement;
      if (!target.closest('.cast-overlay-dialog')) this.dismiss();
    });
  }
}
