// @vitest-environment jsdom
import { afterEach, describe, it, expect, vi } from 'vitest';
import { SubtitleOffsetOverlay } from './subtitle-offset-overlay';
import { Focus } from '../navigation/focus-scope';

afterEach(() => {
  Focus.uninstall();
  document.body.innerHTML = '';
});

function make() {
  const el = document.createElement('div');
  document.body.appendChild(el);
  const onChange = vi.fn();
  const overlay = new SubtitleOffsetOverlay(el, onChange, vi.fn());
  return { el, onChange, overlay };
}

describe('SubtitleOffsetOverlay', () => {
  it('opens showing the seeded value, guidance tips, and focus on the adjuster', () => {
    const { el, overlay } = make();
    overlay.open(0.5);
    expect(overlay.visible).toBe(true);
    expect(el.querySelector('.subs-offset-value')?.textContent).toBe('+0.50 s');
    expect(el.querySelectorAll('.subs-offset-tip')).toHaveLength(2);
    expect(el.querySelector('[data-offset-adjust]')?.classList.contains('focused')).toBe(true);
    expect(el.querySelector('[data-offset-reset]')?.classList.contains('focused')).toBe(false);
  });

  it('nudges right/left by the step on the adjuster and via step clicks', () => {
    const { el, onChange, overlay } = make();
    overlay.open(0);
    overlay.handleAction('right');
    expect(onChange).toHaveBeenLastCalledWith(0.25);
    overlay.handleAction('left');
    overlay.handleAction('left');
    expect(onChange).toHaveBeenLastCalledWith(-0.25);
    expect(el.querySelector('.subs-offset-value')?.textContent).toBe('-0.25 s');

    (el.querySelector('[data-offset-step="1"]') as HTMLElement).click();
    expect(onChange).toHaveBeenLastCalledWith(0);
    (el.querySelector('[data-offset-step="-1"]') as HTMLElement).click();
    expect(onChange).toHaveBeenLastCalledWith(-0.25);
  });

  it('does not fire onChange past the clamp edge', () => {
    const { onChange, overlay } = make();
    overlay.open(60);
    overlay.handleAction('right');
    expect(onChange).not.toHaveBeenCalled();
  });

  it('closes without resetting when select is pressed on the adjuster or OK button', () => {
    const { el, onChange, overlay } = make();
    overlay.open(2);
    overlay.handleAction('select');
    expect(overlay.visible).toBe(false);
    expect(onChange).not.toHaveBeenCalled();

    overlay.open(2);
    overlay.handleAction('down');
    expect(el.querySelector('[data-offset-ok]')?.classList.contains('focused')).toBe(true);
    overlay.handleAction('select');
    expect(overlay.visible).toBe(false);
    expect(onChange).not.toHaveBeenCalled();

    overlay.open(2);
    (el.querySelector('[data-offset-ok]') as HTMLElement).click();
    expect(overlay.visible).toBe(false);
    expect(onChange).not.toHaveBeenCalled();
  });

  it('moves Down to OK, Left to Reset, resets without closing, and Up back to the adjuster', () => {
    const { el, onChange, overlay } = make();
    overlay.open(2);
    overlay.handleAction('down');
    expect(el.querySelector('[data-offset-ok]')?.classList.contains('focused')).toBe(true);

    overlay.handleAction('left');
    expect(el.querySelector('[data-offset-reset]')?.classList.contains('focused')).toBe(true);
    overlay.handleAction('select');
    expect(overlay.visible).toBe(true);
    expect(onChange).toHaveBeenLastCalledWith(0);
    expect(el.querySelector('.subs-offset-value')?.textContent).toBe('0.00 s');

    overlay.handleAction('right');
    expect(el.querySelector('[data-offset-ok]')?.classList.contains('focused')).toBe(true);
    overlay.handleAction('up');
    expect(el.querySelector('[data-offset-adjust]')?.classList.contains('focused')).toBe(true);

    overlay.open(2);
    (el.querySelector('[data-offset-reset]') as HTMLElement).click();
    expect(overlay.visible).toBe(true);
    expect(onChange).toHaveBeenLastCalledWith(0);
  });

  it('closes on back', () => {
    const { overlay } = make();
    overlay.open(1);
    overlay.handleAction('back');
    expect(overlay.visible).toBe(false);
  });
});
