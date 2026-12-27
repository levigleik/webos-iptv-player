import type { Action, VodQueueItem } from '../types';
import { CONFIG } from '../config';
import { t } from '../i18n';
import { Focus, type FocusScope } from '../navigation/focus-scope';
import { $, hide, html, inShownView, raw, show } from '../utils/dom';
import { morph } from '../utils/morph';
import { PLAY_ICON } from './icons';
import { upNextCard } from './player-osd';

const CARD_KEY = 'next-episode';

export interface NextEpisodeCardOptions {
  isOsdVisible: () => boolean;
  onPlay: () => void;
}

/** The next episode, offered over the closing credits: it shows by itself for
 *  a moment, then only along with the OSD. It never takes the keys on its own,
 *  so OK keeps pausing until Down moves to it. */
export class NextEpisodeCard {
  private item: VodQueueItem | null = null;
  private peeking = false;
  private peekTimer: ReturnType<typeof setTimeout> | null = null;
  private shown = false;
  private focused = false;
  private scope: FocusScope | null = null;
  private failedImage = '';

  constructor(private container: HTMLElement, private options: NextEpisodeCardOptions) {
    const root = this.root();
    if (!root) return;
    root.addEventListener('click', () => { if (this.shown) this.options.onPlay(); });
    root.addEventListener('error', (e: Event) => {
      const src = e.target instanceof HTMLImageElement ? e.target.getAttribute('src') : null;
      if (!src) return;
      this.failedImage = src;
      if (this.shown) this.render();
    }, true);
  }

  /** In the credits, whether or not the card is on screen. */
  isOffered(): boolean {
    return this.item !== null;
  }

  /** The episode on offer, or null outside the credits. Called on every
   *  timeupdate, so it touches the DOM only on a change. */
  update(item: VodQueueItem | null): void {
    if (item?.itemId !== this.item?.itemId) {
      this.item = item;
      if (item) this.peek();
      else this.endPeek();
      if (item && this.shown) this.render();
    }
    this.sync();
  }

  /** Show or hide with the OSD, once the card's own moment has passed. */
  sync(): void {
    const visible = this.item !== null && (this.peeking || this.options.isOsdVisible());
    if (visible === this.shown) return;
    const root = this.root();
    if (!root) return;
    this.shown = visible;
    if (visible) {
      this.render();
      show(root);
    } else {
      this.release();
      hide(root);
    }
  }

  focus(): boolean {
    const root = this.root();
    if (!root || !this.shown) return false;
    if (!this.scope) {
      this.scope = Focus.register({
        id: 'player.next-episode',
        root,
        when: () => inShownView(root),
        defaultKey: () => CARD_KEY,
      });
    }
    if (!this.focused) {
      this.focused = true;
      Focus.push(this.scope);
    }
    this.scope.focus(CARD_KEY, 'key');
    this.peek(); // stays up for as long as it is being used
    return true;
  }

  /** True when the focused card took the key; Left/Right release it and fall through to seek. */
  handleAction(action: Action): boolean {
    if (!this.focused) return false;
    switch (action) {
      case 'select':
        this.options.onPlay();
        return true;
      case 'down':
        this.peek();
        return true;
      case 'up':
        this.release();
        return true;
      case 'back':
        this.release();
        this.endPeek();
        this.sync();
        return true;
      case 'left':
      case 'right':
        this.release();
        return false;
      default:
        return false;
    }
  }

  release(): void {
    if (!this.focused || !this.scope) return;
    this.focused = false;
    Focus.pop(this.scope);
  }

  private peek(): void {
    this.endPeek();
    this.peeking = true;
    this.peekTimer = setTimeout(() => {
      this.endPeek();
      this.sync();
    }, CONFIG.PLAYER.NEXT_EPISODE_PEEK_MS);
  }

  private endPeek(): void {
    if (this.peekTimer) clearTimeout(this.peekTimer);
    this.peekTimer = null;
    this.peeking = false;
  }

  private root(): HTMLElement | null {
    return $('#next-episode', this.container) as HTMLElement | null;
  }

  private render(): void {
    const root = this.root();
    if (!root || !this.item) return;
    const next = upNextCard(this.item);
    const image = next.image !== this.failedImage ? next.image : '';
    morph(root, html`
      <button class="next-episode-btn" data-key="${CARD_KEY}">
        ${image ? html`<img class="next-episode-still" data-key="next-still:${image}" src="${image}" alt="">` : ''}
        <span class="next-episode-text">
          <span class="next-episode-icon">${raw(PLAY_ICON)}</span>
          <span class="next-episode-lines">
            <span class="next-episode-label">${t('player.upNext')}</span>
            <span class="next-episode-title">${next.detail || next.title}</span>
          </span>
        </span>
      </button>
    `);
  }
}
