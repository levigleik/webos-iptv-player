import type { Action } from '../types';
import { html } from '../utils/dom';
import { morph } from '../utils/morph';
import { Focus, Tier, type FocusScope, type Via } from '../navigation/focus-scope';
import { createLogger } from '../utils/logger';
import { VirtualList } from '../utils/virtual-list';

const log = createLogger('CatalogColumn');

// How long the focus rests on an entry before the content follows it.
export const COLUMN_PICK_DELAY_MS = 350;

// A row and the gap under it; a row that starts a group adds its divider.
const ROW_SIZE = 64;
const DIVIDER_SIZE = 25;
// The list's height under the title, until it has been laid out.
const LIST_VIEWPORT = 940;

export interface ColumnEntry {
  id: string;
  label: string;
  count?: string;
  // Starts a new group under a divider (the categories after the collections).
  divider?: boolean;
}

export interface ColumnHandlers {
  // The focus rested on an entry, or the pointer picked it: show it.
  onPick: (id: string) => void;
  // Right or OK: hand the keys to the content.
  onEnter: () => void;
  // Back in the column: the step toward the section menu.
  onBack: () => void;
}

// The Movies/Series category column: Featured, the viewer's collections, and
// every category. It takes the keys only while pushed on the Focus stack,
// as the section menu does, so the catalog's own scope keeps its place.
export class CatalogColumn {
  readonly el: HTMLElement;
  readonly scope: FocusScope;
  private entries: ColumnEntry[] = [];
  private title = '';
  private selected = '';
  private index = 0;
  private focused = false;
  private shown = false;
  private pickTimer: ReturnType<typeof setTimeout> | null = null;
  // Providers can list thousands of categories: only the rows in view render.
  private readonly rows = new VirtualList({ overscan: 6, fallbackViewportSize: LIST_VIEWPORT });
  private windowKey = '';

  constructor(name: string, private readonly isVisible: () => boolean, private readonly handlers: ColumnHandlers) {
    this.el = document.createElement('aside');
    this.el.className = 'catalog-column hidden';
    // The list's top padding sits above the first row.
    this.rows.setLeadingSize(6);
    // Clicks pick here; the global click handler must not also send Select.
    this.el.setAttribute('data-self-activate', '');
    this.scope = Focus.register({
      id: `${name}.column`,
      root: () => this.el,
      tier: Tier.panel,
      when: () => this.shown && this.isVisible(),
      defaultKey: () => this.keyAt(this.indexOf(this.selected)),
      onEnter: () => this.focus('key'),
      onAction: action => this.handleAction(action),
      leaveFor: { left: 'tabbar' },
    });
    this.el.addEventListener('click', (e: MouseEvent) => {
      const item = (e.target as HTMLElement).closest<HTMLElement>('[data-column-id]');
      if (!item) return;
      this.index = this.indexOf(item.dataset.columnId ?? '');
      this.pick();
    });
    this.el.addEventListener('nav:hover', (e: Event) => {
      const item = (e.target as HTMLElement).closest<HTMLElement>('[data-column-id]');
      if (!item) return;
      if (!this.focused) this.focus('pointer');
      this.index = this.indexOf(item.dataset.columnId ?? '');
      this.scope.focus(this.keyAt(this.index), 'pointer');
    });
    this.el.addEventListener('scroll', (e: Event) => {
      const list = e.target as HTMLElement;
      if (!list.classList?.contains('catalog-column-list')) return;
      this.rows.setScrollOffset(list.scrollTop);
      if (this.windowFor(list) !== this.windowKey) this.render();
    }, true);
    // The pointer on the content hands the keys back to it.
    document.addEventListener('nav:hover', (e: Event) => {
      if (!this.focused || Focus.owner() !== this.scope) return;
      const target = e.target;
      if (!(target instanceof Node) || this.el.contains(target)) return;
      if (this.el.parentElement?.contains(target)) this.blur();
    });
  }

  get hasFocus(): boolean { return this.focused; }

  setShown(shown: boolean): void {
    if (shown === this.shown) return;
    this.shown = shown;
    this.el.classList.toggle('hidden', !shown);
    if (!shown) this.blur();
  }

  // The list and the entry the content shows; the focus stays where it is.
  update(title: string, entries: ColumnEntry[], selected: string): void {
    const focusedId = this.focused ? this.entries[this.index]?.id : undefined;
    this.title = title;
    this.entries = entries;
    this.selected = selected;
    this.index = this.indexOf(focusedId ?? selected);
    this.rows.setItemSizes(entries.map(entry => ROW_SIZE + (entry.divider ? DIVIDER_SIZE : 0)));
    this.reveal(this.index);
    this.render();
  }

  focus(via: Via): void {
    if (!this.shown) return;
    if (!this.focused) {
      this.focused = true;
      this.index = this.indexOf(this.selected);
      Focus.push(this.scope);
    }
    this.reveal(this.index);
    this.render();
    this.scope.focus(this.keyAt(this.index), via);
  }

  blur(): void {
    this.cancelPick();
    if (!this.focused) return;
    this.focused = false;
    Focus.pop(this.scope);
  }

  private handleAction(action: Action): void {
    switch (action) {
      case 'up':
      case 'down': {
        const next = this.index + (action === 'up' ? -1 : 1);
        if (next < 0 || next >= this.entries.length) return;
        this.index = next;
        if (this.reveal(next)) this.render();
        this.scope.focus(this.keyAt(next), 'key');
        this.schedulePick();
        return;
      }
      case 'right':
      case 'select':
        if (this.entries[this.index]?.id !== this.selected) this.pick();
        else this.cancelPick();
        this.handlers.onEnter();
        return;
      case 'left':
        this.scope.leave('left');
        return;
      case 'back':
        this.handlers.onBack();
        return;
      default:
        return;
    }
  }

  private schedulePick(): void {
    this.cancelPick();
    this.pickTimer = setTimeout(() => {
      this.pickTimer = null;
      this.pick();
    }, COLUMN_PICK_DELAY_MS);
  }

  private cancelPick(): void {
    if (this.pickTimer) clearTimeout(this.pickTimer);
    this.pickTimer = null;
  }

  private pick(): void {
    this.cancelPick();
    const entry = this.entries[this.index];
    if (!entry || entry.id === this.selected) return;
    log.debug('Column entry picked', 'event=catalog.column.pick',
      `kind=${entry.id === 'featured' ? 'featured' : entry.id.charAt(0) === 'c' ? 'category' : 'collection'}`);
    this.selected = entry.id;
    this.render();
    this.handlers.onPick(entry.id);
  }

  private indexOf(id: string): number {
    return Math.max(0, this.entries.findIndex(entry => entry.id === id));
  }

  private keyAt(index: number): string | null {
    const entry = this.entries[index];
    return entry ? `col:${entry.id}` : null;
  }

  private listEl(): HTMLElement | null {
    return this.el.querySelector<HTMLElement>('.catalog-column-list');
  }

  // Scroll the row into the list's view; true when the shown rows change.
  private reveal(index: number): boolean {
    const list = this.listEl();
    if (!this.rows.ensureVisible(index, list?.clientHeight || LIST_VIEWPORT)) return false;
    if (list) list.scrollTop = this.rows.scrollOffset;
    return true;
  }

  private windowFor(list: HTMLElement | null): string {
    const range = this.rows.getRange(this.entries.length, list?.clientHeight || LIST_VIEWPORT);
    return `${String(range.start)}:${String(range.end)}`;
  }

  private render(): void {
    const list = this.listEl();
    const range = this.rows.getRange(this.entries.length, list?.clientHeight || LIST_VIEWPORT);
    this.windowKey = `${String(range.start)}:${String(range.end)}`;
    morph(this.el, html`
      <h1 class="catalog-column-title">${this.title}</h1>
      <div class="catalog-column-list" data-nav-container>
        <div class="catalog-column-track" style="height:${this.rows.getTotalSize(this.entries.length)}px">
          ${this.entries.slice(range.start, range.end).map((entry, offset) => html`
            <div class="catalog-column-slot" data-key="slot:${entry.id}"
                 style="top:${this.rows.getItemOffset(range.start + offset)}px">
              ${entry.divider ? html`<div class="catalog-column-divider" aria-hidden="true"></div>` : ''}
              <div class="catalog-column-item${entry.id === this.selected ? ' selected' : ''}" data-focusable
                   data-key="col:${entry.id}" data-column-id="${entry.id}">
                <span class="catalog-column-label">${entry.label}</span>${entry.count
                  ? html`<span class="catalog-column-count">${entry.count}</span>` : ''}
              </div>
            </div>
          `)}
        </div>
      </div>
    `);
    const shown = this.listEl();
    if (shown && shown.scrollTop !== this.rows.scrollOffset) shown.scrollTop = this.rows.scrollOffset;
  }
}
