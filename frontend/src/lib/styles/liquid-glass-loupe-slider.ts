import { createGlass } from '../vendor/liquidglass/liquid-glass.js';
import { contentOptics, type GlassSettings } from './liquid-glass-settings.ts';

/**
 * The thick "loupe" slider of the Android treadmill controls (TreadmillLiquidControls.kt), for a
 * `.rn-slider.rn-slider-loupe` host: a recessed well, a gradient fill that follows the finger, a white grip
 * set into the fill's end and, while held, a glass loupe that blooms out of the grip, stretches with drag
 * speed and settles back when released. Geometry and spring constants are the Android ones.
 *
 * The native range input stays on top for keyboard and assistive technology; pointer drags are read here so
 * the fill can move continuously between steps, as it does on the phone.
 */

const TOUCH = 44;
const INSET = 4;
const GRIP_W = 4;
const GRIP_INSET = 8;
const STUB = GRIP_INSET * 2 + GRIP_W * 2.2;
const MAX_STRETCH = 14;
const TAP_BLOOM_MS = 210;
const BLEED = 16;

interface SpringState {
  value: number;
  velocity: number;
  target: number;
  stiffness: number;
  damping: number;
  active: boolean;
}

/** Shared rAF ticker for all damped springs so one animation frame triggers at most one DOM write. */
function createSprings(still: MediaQueryList, onTick: () => void) {
  const states: SpringState[] = [];
  let frame = 0;
  let last = 0;

  function step(now: number) {
    const remainingTotal = Math.min(0.1, (now - last) / 1000 || 1 / 60);
    last = now;
    let anyActive = false;
    for (const s of states) {
      if (!s.active) continue;
      let remaining = remainingTotal;
      const c = 2 * s.damping * Math.sqrt(s.stiffness);
      while (remaining > 1e-6) {
        const dt = Math.min(1 / 120, remaining);
        s.velocity += (-s.stiffness * (s.value - s.target) - c * s.velocity) * dt;
        s.value += s.velocity * dt;
        remaining -= dt;
      }
      if (Math.abs(s.velocity) < 1e-4 && Math.abs(s.value - s.target) < 1e-4) {
        s.value = s.target;
        s.velocity = 0;
        s.active = false;
      } else anyActive = true;
    }
    frame = anyActive ? requestAnimationFrame(step) : 0;
    onTick();
  }

  return {
    add(initial: number) {
      const state: SpringState = {
        value: initial,
        velocity: 0,
        target: initial,
        stiffness: 460,
        damping: 0.72,
        active: false,
      };
      states.push(state);
      return {
        get value() {
          return state.value;
        },
        set(next: number, ratio: number, k: number, immediate = false) {
          state.target = next;
          state.damping = ratio;
          state.stiffness = k;
          if (immediate || still.matches) {
            state.value = next;
            state.velocity = 0;
            state.active = false;
            onTick();
          } else {
            state.active = true;
            if (!frame) {
              last = performance.now();
              frame = requestAnimationFrame(step);
            }
          }
        },
      };
    },
    stop() {
      cancelAnimationFrame(frame);
      frame = 0;
      for (const s of states) s.active = false;
    },
  };
}

function span(className: string, parent?: HTMLElement) {
  const node = document.createElement('span');
  node.className = className;
  parent?.append(node);
  return node;
}

export function enhanceLoupeSlider(input: HTMLInputElement, settings: GlassSettings) {
  const host = input.parentElement!;
  const decoration = span('rn-slider-decoration rn-loupe');
  decoration.setAttribute('aria-hidden', 'true');
  function buildTrack() {
    const track = span('rn-loupe-track');
    const fill = span('rn-loupe-fill', track);
    const dots = [0.25, 0.5, 0.75, 1].map((stop) => {
      const dot = span('rn-loupe-dot', track);
      dot.dataset.stop = String(stop);
      return dot;
    });
    return { track, fill, dots };
  }
  const base = buildTrack();
  const lens = span('rn-loupe-lens');
  const copy = buildTrack();
  lens.append(copy.track);
  const shadow = span('rn-loupe-shadow');
  const grip = span('rn-loupe-grip');
  decoration.append(base.track, shadow, lens, grip);
  host.append(decoration);
  host.classList.add('rn-slider-ready');

  const motion = matchMedia('(prefers-reduced-motion: reduce)');
  const isDisabled = () => input.matches(':disabled');
  const isUnset = () => host.classList.contains('unset');
  const min = () => Number(input.min || 0);
  const max = () => Number(input.max || 100);
  const stepSize = () => Number(input.step || 1);
  const valueFraction = () => Math.min(1, Math.max(0, (input.valueAsNumber - min()) / (max() - min() || 1)));

  let pointer: number | null = null;
  let dragging = false;
  let destroyed = false;
  let downX = 0;
  let lastX = 0;
  let lastMove = 0;
  let bloomTimer: ReturnType<typeof setTimeout> | undefined;
  let idleTimer: ReturnType<typeof setTimeout> | undefined;

  const glass = createGlass(lens, { clip: true, ...contentOptics(settings, 0.43) });

  const springs = createSprings(motion, render);
  const position = springs.add(valueFraction());
  const bloom = springs.add(0);
  const breathing = springs.add(0);
  const stretching = springs.add(0);
  const shimmer = springs.add(0);

  function render() {
    const width = host.clientWidth;
    if (!width) return;
    const unset = isUnset();
    const shown = position.value;
    const p = unset ? 0 : Math.max(0, bloom.value);
    const pc = Math.min(1, p);
    const reduced = motion.matches;
    const showLens = !unset && !reduced && pc >= 0.008;
    const glassAlpha = showLens ? pc * pc * (3 - 2 * pc) : 0;
    // The track breathes out by a hairline while held (static when reduced motion or unset).
    const vPad = INSET + (1 - (unset || reduced ? 0 : breathing.value));
    const h = TOUCH - vPad * 2;
    const fillRight = STUB + Math.max(0, width - STUB) * shown;
    const restX = Math.min(Math.max(fillRight - GRIP_INSET - GRIP_W / 2, GRIP_INSET), width - GRIP_INSET);
    const stretch = reduced ? 0 : stretching.value;
    const stretchPx = MAX_STRETCH * stretch * pc;
    const liftW = Math.min(h * 1.38 + stretchPx, width);
    const liftH = Math.min(TOUCH - 1.5, h * 1.12) * (1 - 0.08 * Math.abs(stretch) * pc);
    const startW = liftW * 0.56;
    const startH = liftH * 0.64;
    const loupeW = startW + (liftW - startW) * p;
    const loupeH = Math.min(startH + (liftH - startH) * p, TOUCH - 1);
    const lifted = Math.min(Math.max(fillRight, loupeW / 2), width - loupeW / 2);
    const cx = restX + (lifted - restX) * (reduced ? 0 : pc);
    const left = Math.min(Math.max(cx - loupeW / 2, 0), width - loupeW);
    const top = (TOUCH - loupeH) / 2;

    // Keep the cached displacement map dimensions fixed during velocity stretch so feImage stretches one PNG.
    const baseH = TOUCH - INSET * 2;
    const mapW = Math.round(Math.min(baseH * 1.38, width));
    const mapH = Math.round(Math.min(TOUCH - 1.5, baseH * 1.12));

    for (const { track, fill, dots } of [base, copy]) {
      Object.assign(track.style, { top: `${vPad}px`, height: `${h}px` });
      fill.style.width = `${fillRight}px`;
      const dotInset = h * 0.4;
      for (const dot of dots) {
        const x = dotInset + (width - dotInset * 2) * Number(dot.dataset.stop);
        dot.style.left = `${x}px`;
        dot.style.opacity = unset || x > fillRight + 5 ? '' : '0';
      }
    }
    copy.track.style.width = `${width}px`;
    copy.track.style.top = `${BLEED + vPad}px`;
    const radius = `${loupeH / 2}px`;
    for (const node of [lens, shadow]) node.style.borderRadius = radius;
    Object.assign(shadow.style, {
      width: `${loupeW}px`,
      height: `${loupeH}px`,
      transform: `translate(${left}px, ${top}px)`,
      opacity: String(glassAlpha),
    });
    lens.style.opacity = showLens ? String(Math.min(1, pc / 0.16)) : '0';
    lens.style.setProperty('--loupe-light', String((reduced ? 0 : shimmer.value) * 0.45));
    glass.update({
      x: left + BLEED,
      y: top + BLEED,
      width: loupeW,
      height: loupeH,
      radius: loupeH / 2,
      mapWidth: mapW,
      mapHeight: mapH,
      mapRadius: Math.round(mapH / 2),
      hidden: !showLens,
    });
    const coreScale = reduced ? 0 : pc;
    const coreW = GRIP_W * (1 + 0.18 * coreScale);
    const coreH = h * 0.46 * (1 + 0.16 * coreScale);
    Object.assign(grip.style, {
      width: `${coreW}px`,
      height: `${coreH}px`,
      transform: `translate(${cx - coreW / 2}px, ${TOUCH / 2 - coreH / 2}px)`,
    });
    grip.style.setProperty('--grip-shadow', String(0.14 + 0.06 * glassAlpha));
    host.style.setProperty('--slider-fraction', String(shown));
    host.style.setProperty('--loupe-x', `${cx}px`);
    host.style.setProperty('--loupe-press', String(pc));
  }

  const held = () => pointer !== null && (!isUnset() || dragging);
  function updatePress() {
    const on = !isUnset() && (held() || bloomTimer !== undefined);
    if (on) bloom.set(1, 0.74, 460);
    else bloom.set(0, 0.84, 340);
    breathing.set(held() && !isUnset() ? 1 : 0, 0.82, 420);
    host.classList.toggle('rn-slider-pressing', on);
  }
  function settle() {
    position.set(valueFraction(), 0.72, 460);
  }

  function releaseAll() {
    pointer = null;
    dragging = false;
    clearTimeout(bloomTimer);
    bloomTimer = undefined;
    clearTimeout(idleTimer);
    stretching.set(0, 0.54, 420);
    shimmer.set(0, 0.72, 340);
    settle();
    updatePress();
  }

  // Android: pick() maps the touch inside a quarter-height inset and steps the value, with a tick per step.
  function pick(x: number, forceInput = false) {
    const rect = input.getBoundingClientRect();
    const inset = rect.height * 0.25;
    const raw = Math.min(1, Math.max(0, (x - rect.left - inset) / Math.max(1, rect.width - 2 * inset)));
    const steps = Math.round(((max() - min()) * raw) / stepSize());
    const next = String(min() + steps * stepSize());
    const changed = input.value !== next;
    if (changed || forceInput) {
      input.value = next;
      input.dispatchEvent(new Event('input', { bubbles: true }));
      if (changed) navigator.vibrate?.(4);
    }
    return raw;
  }

  function syncAfterClass() {
    queueMicrotask(() => {
      if (destroyed) return;
      updatePress();
      render();
    });
  }

  function down(event: PointerEvent) {
    if (event.button !== 0 || isDisabled()) return;
    event.preventDefault();
    input.focus({ preventScroll: true });
    pointer = event.pointerId;
    dragging = false;
    downX = lastX = event.clientX;
    try {
      input.setPointerCapture(event.pointerId);
    } catch {
      // Synthetic pointers may not support capture.
    }
    if (!isUnset()) updatePress();
  }
  function move(event: PointerEvent) {
    if (event.pointerId !== pointer) return;
    if (isDisabled()) {
      releaseAll();
      return;
    }
    if (!dragging && Math.abs(event.clientX - downX) < 3) return;
    const wasUnset = isUnset();
    dragging = true;
    const raw = pick(event.clientX, wasUnset);
    // When choosing from unset, jump straight to the finger instead of sliding from the hidden midpoint.
    position.set(raw, 0.85, 1400, motion.matches || wasUnset);
    if (wasUnset) syncAfterClass();
    const dx = event.clientX - lastX;
    lastX = event.clientX;
    if (Math.abs(dx) > 0.25 && !motion.matches) {
      const norm = MAX_STRETCH * 3;
      stretching.set(Math.min(1, Math.abs(dx) / norm), 0.54, 420);
      shimmer.set(Math.max(-1, Math.min(1, dx / norm)), 0.72, 340);
      lastMove = performance.now();
      clearTimeout(idleTimer);
      idleTimer = setTimeout(() => {
        if (performance.now() - lastMove >= 60) {
          stretching.set(0, 0.54, 420);
          shimmer.set(0, 0.72, 340);
        }
      }, 60);
    }
  }
  function up(event: PointerEvent) {
    if (event.pointerId !== pointer) return;
    pointer = null;
    if (!dragging && event.type === 'pointerup') {
      const wasUnset = isUnset();
      const raw = pick(event.clientX, wasUnset);
      if (wasUnset) position.set(raw, 0.72, 460, true);
      // A tap flashes the loupe briefly, as on the phone.
      clearTimeout(bloomTimer);
      bloomTimer = setTimeout(() => {
        bloomTimer = undefined;
        updatePress();
      }, TAP_BLOOM_MS);
      input.dispatchEvent(new Event('change', { bubbles: true }));
      if (wasUnset) syncAfterClass();
    } else if (dragging) input.dispatchEvent(new Event('change', { bubbles: true }));
    dragging = false;
    stretching.set(0, 0.54, 420);
    shimmer.set(0, 0.72, 340);
    settle();
    updatePress();
  }
  function lostCapture(event: PointerEvent) {
    if (event.pointerId === pointer) releaseAll();
  }
  const keyDown = (event: KeyboardEvent) => {
    if (isDisabled()) return;
    if (['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown', 'Home', 'End', 'PageUp', 'PageDown'].includes(event.key)) {
      clearTimeout(bloomTimer);
      bloomTimer = setTimeout(() => {
        bloomTimer = undefined;
        updatePress();
      }, TAP_BLOOM_MS);
      syncAfterClass();
    }
  };
  const sync = () => {
    if (!dragging) {
      settle();
      render();
      if (isUnset()) syncAfterClass();
    }
  };

  input.addEventListener('pointerdown', down);
  input.addEventListener('pointermove', move);
  input.addEventListener('pointerup', up);
  input.addEventListener('pointercancel', up);
  input.addEventListener('lostpointercapture', lostCapture);
  input.addEventListener('keydown', keyDown);
  input.addEventListener('input', sync);
  input.addEventListener('change', sync);
  window.addEventListener('blur', releaseAll);
  motion.addEventListener('change', render);
  const resize = new ResizeObserver(render);
  resize.observe(host);
  render();

  return {
    update(next: GlassSettings) {
      glass.update(contentOptics(next, 0.43));
      if (isDisabled()) releaseAll();
      else sync();
    },
    destroy() {
      destroyed = true;
      springs.stop();
      clearTimeout(bloomTimer);
      clearTimeout(idleTimer);
      resize.disconnect();
      glass.destroy();
      decoration.remove();
      host.classList.remove('rn-slider-ready', 'rn-slider-pressing');
      for (const name of ['--slider-fraction', '--loupe-x', '--loupe-press']) host.style.removeProperty(name);
      input.removeEventListener('pointerdown', down);
      input.removeEventListener('pointermove', move);
      input.removeEventListener('pointerup', up);
      input.removeEventListener('pointercancel', up);
      input.removeEventListener('lostpointercapture', lostCapture);
      input.removeEventListener('keydown', keyDown);
      input.removeEventListener('input', sync);
      input.removeEventListener('change', sync);
      window.removeEventListener('blur', releaseAll);
      motion.removeEventListener('change', render);
    },
  };
}
