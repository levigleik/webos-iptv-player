// @vitest-environment jsdom
import { describe, it, expect, vi, afterEach } from 'vitest';
import { setHeroBackground } from './hero-transition';

function createHero(initialUrl = ''): { hero: HTMLElement; prev: HTMLElement } {
  const hero = document.createElement('div');
  hero.className = 'catalog-hero';
  if (initialUrl) hero.style.backgroundImage = `url('${initialUrl}')`;
  const prev = document.createElement('div');
  prev.className = 'catalog-hero-prev';
  hero.appendChild(prev);
  document.body.appendChild(hero);
  return { hero, prev };
}

afterEach(() => {
  delete document.documentElement.dataset.animation;
  document.body.innerHTML = '';
  vi.restoreAllMocks();
  vi.useRealTimers();
});

describe('setHeroBackground', () => {
  it('updates the hero background immediately without crossfade outside full mode', () => {
    document.documentElement.dataset.animation = 'reduced';
    const { hero, prev } = createHero('http://host/a.jpg');

    setHeroBackground(hero, 'http://host/b.jpg');

    expect(hero.style.backgroundImage).toContain('http://host/b.jpg');
    expect(prev.classList.contains('catalog-hero-prev--active')).toBe(false);
    expect(prev.style.backgroundImage).toBe('');
  });

  it('crossfades the previous image out in full mode and cleans up on transitionend', () => {
    document.documentElement.dataset.animation = 'full';
    const frames: FrameRequestCallback[] = [];
    vi.spyOn(window, 'requestAnimationFrame').mockImplementation((cb) => {
      frames.push(cb);
      return frames.length;
    });
    const { hero, prev } = createHero('http://host/a.jpg');

    setHeroBackground(hero, 'http://host/b.jpg');

    expect(hero.style.backgroundImage).toContain('http://host/b.jpg');
    expect(prev.style.backgroundImage).toContain('http://host/a.jpg');
    expect(prev.classList.contains('catalog-hero-prev--active')).toBe(true);
    expect(prev.classList.contains('catalog-hero-prev--fade')).toBe(false);

    // Frame 1 schedules frame 2; frame 2 starts the fade-out.
    frames.shift()!(16);
    expect(prev.classList.contains('catalog-hero-prev--fade')).toBe(false);
    frames.shift()!(32);
    expect(prev.classList.contains('catalog-hero-prev--fade')).toBe(true);

    prev.dispatchEvent(new Event('transitionend'));
    expect(prev.classList.contains('catalog-hero-prev--active')).toBe(false);
    expect(prev.classList.contains('catalog-hero-prev--fade')).toBe(false);
    expect(prev.style.backgroundImage).toBe('');
  });

  it('cancels an in-flight crossfade when a newer title is focused rapidly', () => {
    document.documentElement.dataset.animation = 'full';
    const frames: Map<number, FrameRequestCallback> = new Map();
    let nextId = 1;
    vi.spyOn(window, 'requestAnimationFrame').mockImplementation((cb) => {
      const id = nextId++;
      frames.set(id, cb);
      return id;
    });
    const cancelSpy = vi.spyOn(window, 'cancelAnimationFrame').mockImplementation((id) => {
      frames.delete(id);
    });
    const { hero, prev } = createHero('http://host/a.jpg');

    setHeroBackground(hero, 'http://host/b.jpg');
    setHeroBackground(hero, 'http://host/c.jpg');

    expect(cancelSpy).toHaveBeenCalledTimes(1);
    expect(hero.style.backgroundImage).toContain('http://host/c.jpg');
    expect(prev.style.backgroundImage).toContain('http://host/b.jpg');
    expect(prev.classList.contains('catalog-hero-prev--fade')).toBe(false);
  });

  it('does not start a crossfade when the background URL is unchanged or previously empty', () => {
    document.documentElement.dataset.animation = 'full';
    const rafSpy = vi.spyOn(window, 'requestAnimationFrame');
    const { hero, prev } = createHero();

    setHeroBackground(hero, 'http://host/a.jpg');
    expect(rafSpy).not.toHaveBeenCalled();
    expect(prev.classList.contains('catalog-hero-prev--active')).toBe(false);

    setHeroBackground(hero, 'http://host/a.jpg');
    expect(rafSpy).not.toHaveBeenCalled();
  });

  it('cleans up via safety timeout if transitionend never fires', () => {
    vi.useFakeTimers();
    document.documentElement.dataset.animation = 'full';
    vi.spyOn(window, 'requestAnimationFrame').mockImplementation((cb) => {
      cb(16);
      return 1;
    });
    const { hero, prev } = createHero('http://host/a.jpg');

    setHeroBackground(hero, 'http://host/b.jpg');
    expect(prev.classList.contains('catalog-hero-prev--fade')).toBe(true);

    vi.advanceTimersByTime(350);
    expect(prev.classList.contains('catalog-hero-prev--active')).toBe(false);
    expect(prev.style.backgroundImage).toBe('');
  });
});
