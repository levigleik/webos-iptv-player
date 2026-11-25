import { cssUrlValue } from './css-url';

interface HeroFadeState {
  frame1: number | null;
  frame2: number | null;
  onEnd: ((e: Event) => void) | null;
  timer: ReturnType<typeof setTimeout> | null;
}

const FADE_CLEANUP_MS = 320;
const fadeState = new WeakMap<HTMLElement, HeroFadeState>();

function hasBackground(value: string): boolean {
  return !!value && value !== 'none' && value !== 'url("")' && value !== "url('')";
}

function clearFade(prev: HTMLElement): void {
  const state = fadeState.get(prev);
  if (!state) return;
  if (state.frame1 !== null && typeof cancelAnimationFrame === 'function') cancelAnimationFrame(state.frame1);
  if (state.frame2 !== null && typeof cancelAnimationFrame === 'function') cancelAnimationFrame(state.frame2);
  if (state.onEnd) prev.removeEventListener('transitionend', state.onEnd);
  if (state.timer !== null) clearTimeout(state.timer);
  fadeState.delete(prev);
}

// Updates a browse hero's background immediately; in full animation mode,
// holds the previous image in `.catalog-hero-prev` and fades it out over
// the new one so switching titles crossfades without delaying DOM state.
export function setHeroBackground(hero: HTMLElement, url: string): void {
  const prevValue = hero.style.backgroundImage;
  const bg = url ? cssUrlValue(url) : '';
  hero.style.backgroundImage = bg ? `url('${bg}')` : 'none';
  if (hero.style.backgroundImage === prevValue) return;

  const prev = hero.querySelector<HTMLElement>('.catalog-hero-prev');
  if (!prev) return;
  clearFade(prev);

  if (document.documentElement.dataset.animation !== 'full' || !hasBackground(prevValue)) {
    prev.classList.remove('catalog-hero-prev--active', 'catalog-hero-prev--fade');
    prev.style.backgroundImage = '';
    return;
  }

  prev.classList.remove('catalog-hero-prev--fade');
  prev.style.backgroundImage = prevValue;
  prev.classList.add('catalog-hero-prev--active');

  if (typeof requestAnimationFrame !== 'function') return;

  const finish = (): void => {
    clearFade(prev);
    prev.classList.remove('catalog-hero-prev--active', 'catalog-hero-prev--fade');
    prev.style.backgroundImage = '';
  };

  const state: HeroFadeState = { frame1: null, frame2: null, onEnd: null, timer: null };
  fadeState.set(prev, state);

  // Two frames ensure the browser paints the old image at opacity 1 before
  // starting the fade-out transition, without forcing a synchronous reflow.
  state.frame1 = requestAnimationFrame(() => {
    state.frame1 = null;
    state.frame2 = requestAnimationFrame(() => {
      state.frame2 = null;
      const onEnd = (e: Event): void => {
        if (e.target !== prev) return;
        finish();
      };
      state.onEnd = onEnd;
      prev.addEventListener('transitionend', onEnd);
      state.timer = setTimeout(finish, FADE_CLEANUP_MS);
      prev.classList.add('catalog-hero-prev--fade');
    });
  });
}
