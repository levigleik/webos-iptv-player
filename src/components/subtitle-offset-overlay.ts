import type { Action } from '../types';
import { html, raw, show, hide, inShownView } from '../utils/dom';
import { morph } from '../utils/morph';
import { Focus, type FocusScope, type Via } from '../navigation/focus-scope';
import { CONFIG } from '../config';
import { clampSubtitleOffset, formatSubtitleOffset } from '../utils/subtitle-tracks';
import { CHEVRON_LEFT_ICON, CHEVRON_RIGHT_ICON } from './icons';
import { t } from '../i18n';

type OffsetControl = 'adjust' | 'reset' | 'ok';

/**
 * A modal adjuster shown over the player for nudging the subtitle offset.
 * Focus starts on the adjuster (`adjust`), where Left/Right nudge by
 * CONFIG.PLAYER.SUBTITLE_OFFSET_STEP and OK closes while keeping the value.
 * Down moves to the bottom button row (`ok` on the right, `reset` on the left);
 * Back closes from any control. The card is marked `data-self-activate` so the
 * global click handler skips it (Magic-Remote OK is a click).
 */
export class SubtitleOffsetOverlay {
  private el: HTMLElement;
  private onChange: (seconds: number) => void;
  private onClose: () => void;
  private seconds = 0;
  private isVisible = false;
  private focus: OffsetControl = 'adjust';
  // Registered on the first open: a modal over the player and its menus.
  private scope: FocusScope | null = null;

  constructor(container: HTMLElement, onChange: (seconds: number) => void, onClose: () => void = () => { /* no-op */ }) {
    this.el = container;
    this.onChange = onChange;
    this.onClose = onClose;
    this.el.addEventListener('click', (e: MouseEvent) => {
      const target = e.target as HTMLElement;
      const stepEl = target.closest<HTMLElement>('[data-offset-step]');
      if (stepEl) {
        const dir = Number(stepEl.dataset.offsetStep);
        if (dir === -1 || dir === 1) this.nudge(dir * CONFIG.PLAYER.SUBTITLE_OFFSET_STEP);
        return;
      }
      if (target.closest('[data-offset-reset]')) {
        this.reset();
        return;
      }
      if (target.closest('[data-offset-ok]')) {
        this.close();
      }
    });
  }

  get visible(): boolean {
    return this.isVisible;
  }

  open(seconds: number): void {
    this.seconds = clampSubtitleOffset(seconds);
    this.focus = 'adjust';
    this.isVisible = true;
    this.render();
    show(this.el);
    if (!this.scope) {
      const el = this.el;
      this.scope = Focus.register({
        id: 'player.subtitle_offset',
        root: el,
        restrict: 'self-only',
        when: () => inShownView(el),
        onAction: (action) => this.handleAction(action),
        defaultKey: () => this.focus,
      });
    }
    Focus.push(this.scope);
    this.moveTo('adjust', 'key');
  }

  close(): void {
    if (!this.isVisible) return;
    this.isVisible = false;
    if (this.scope) Focus.pop(this.scope);
    hide(this.el);
    this.onClose();
  }

  handleAction(action: Action): void {
    if (action === 'back') {
      this.close();
      return;
    }
    if (this.focus === 'adjust') {
      if (action === 'left') this.nudge(-CONFIG.PLAYER.SUBTITLE_OFFSET_STEP);
      else if (action === 'right') this.nudge(CONFIG.PLAYER.SUBTITLE_OFFSET_STEP);
      else if (action === 'down') this.moveTo('ok', 'key');
      else if (action === 'select') this.close();
      return;
    }
    if (this.focus === 'ok') {
      if (action === 'left') this.moveTo('reset', 'key');
      else if (action === 'up') this.moveTo('adjust', 'key');
      else if (action === 'select') this.close();
      return;
    }
    if (action === 'right') this.moveTo('ok', 'key');
    else if (action === 'up') this.moveTo('adjust', 'key');
    else if (action === 'select') this.reset();
  }

  private moveTo(control: OffsetControl, via: Via): void {
    this.focus = control;
    this.scope?.focus(control, via);
    Focus.flush();
  }

  private nudge(delta: number): void {
    const next = clampSubtitleOffset(this.seconds + delta);
    if (next !== this.seconds) { this.seconds = next; this.onChange(next); }
    this.render();
  }

  private reset(): void {
    if (this.seconds !== 0) { this.seconds = 0; this.onChange(0); }
    this.render();
  }

  private render(): void {
    morph(this.el, html`
      <div class="subs-offset-card" data-self-activate>
        <div class="subs-offset-title">${t('player.subtitleSync')}</div>
        <div class="subs-offset-adjuster" data-focusable data-key="adjust" data-offset-adjust>
          <button type="button" class="subs-offset-step" data-offset-step="-1" tabindex="-1" aria-label="-0.25 s">${raw(CHEVRON_LEFT_ICON)}</button>
          <div class="subs-offset-value">${formatSubtitleOffset(this.seconds)}</div>
          <button type="button" class="subs-offset-step" data-offset-step="1" tabindex="-1" aria-label="+0.25 s">${raw(CHEVRON_RIGHT_ICON)}</button>
        </div>
        <div class="subs-offset-tips">
          <div class="subs-offset-tip">
            <span class="subs-offset-tip-badge">-</span>
            <span>${t('subtitle.syncTipLate')}</span>
          </div>
          <div class="subs-offset-tip">
            <span class="subs-offset-tip-badge">+</span>
            <span>${t('subtitle.syncTipEarly')}</span>
          </div>
        </div>
        <div class="subs-offset-hint">${t('subtitle.syncHint')}</div>
        <div class="subs-offset-actions">
          <button type="button" class="subs-offset-btn subs-offset-reset" data-focusable data-key="reset" data-offset-reset>${t('subtitle.reset')}</button>
          <button type="button" class="subs-offset-btn subs-offset-ok" data-focusable data-key="ok" data-offset-ok>${t('common.ok')}</button>
        </div>
      </div>
    `);
  }
}
