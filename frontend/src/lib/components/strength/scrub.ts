/**
 * Drag a set's number up or down to change it, the way gym logs let you nudge a weight
 * without the keyboard. On touch screens a brief hold enters scrubbing so normal vertical
 * swipes still scroll the page; a tap (or click) focuses the field for typing.
 */

export interface ScrubRange {
  step: number;
  min: number;
  max: number;
}

export interface ScrubOptions extends ScrubRange {
  /** Where an empty field starts from, such as the set above; 0 when there is none. */
  base: () => string;
  set: (value: string, delta: number) => void;
  /** A drag (not a tap) has begun or ended; the field shows its value stack meanwhile. */
  onscrub?: (active: boolean) => void;
}

/** Vertical travel per step. Small enough that a thumb covers ±10 reps without leaving the row. */
export const PIXELS_PER_STEP = 14;
/** Brief stationary hold before a touch drag takes over from page scrolling. */
export const TOUCH_HOLD_MS = 200;
/** Movement below this is a tap (or stationary hold), not a drag or scroll. */
const SLOP = 6;
const TOUCH_SLOP = 8;

function parse(value: string): number | null {
  const text = value.trim().replace(',', '.');
  if (!/^\d+(\.\d+)?$/.test(text)) return null;
  return Number(text);
}

/** `start` moved by whole steps, clamped, with float noise (2.5 × 3) rounded to the gram. */
export function scrubbed(start: string, base: string, steps: number, range: ScrubRange): string {
  const from = parse(start) ?? parse(base) ?? 0;
  const value = Math.min(range.max, Math.max(range.min, from + steps * range.step));
  return String(Math.round(value * 100) / 100);
}

export function scrub(node: HTMLInputElement, initial: ScrubOptions) {
  let options = initial;
  let pointer: number | null = null;
  let touchId: number | null = null;
  let startX = 0;
  let startY = 0;
  let start = '';
  let applied = 0;
  let dragging = false;
  let touchDragging = false;
  let pressedWith = '';
  let holdTimer: ReturnType<typeof setTimeout> | undefined;

  const isDisabled = () => node.matches(':disabled');

  function clearHold() {
    clearTimeout(holdTimer);
    holdTimer = undefined;
  }

  function endScrub() {
    clearHold();
    const wasActive = dragging || touchDragging;
    pointer = null;
    touchId = null;
    dragging = false;
    touchDragging = false;
    if (wasActive) options.onscrub?.(false);
  }

  function stepTo(travel: number) {
    const steps = Math.trunc(travel / PIXELS_PER_STEP);
    if (steps === applied) return;
    const delta = steps - applied;
    applied = steps;
    options.set(scrubbed(start, options.base(), steps, options), delta);
    navigator.vibrate?.(4);
  }

  function down(event: PointerEvent) {
    pressedWith = event.pointerType;
    // Touch is handled via touchstart/touchmove so a brief hold can take over from scrolling cleanly.
    if (event.pointerType === 'touch') return;
    if (event.button !== 0 || isDisabled() || document.activeElement === node) return;
    pointer = event.pointerId;
    startY = event.clientY;
    start = node.value;
    applied = 0;
    dragging = false;
  }

  // A mouse press on an unfocused field would focus and start selecting text at once; focus waits for a plain click.
  // Once focused, mouse clicks and drags position the caret and select text normally.
  function mousedown(event: MouseEvent) {
    if (pressedWith === 'mouse' && event.button === 0 && !isDisabled() && document.activeElement !== node)
      event.preventDefault();
  }

  function move(event: PointerEvent) {
    if (event.pointerId !== pointer) return;
    if (isDisabled()) {
      endScrub();
      return;
    }
    const travel = startY - event.clientY;
    if (!dragging) {
      if (Math.abs(travel) < SLOP) return;
      dragging = true;
      try {
        node.setPointerCapture(event.pointerId);
      } catch {
        // Synthetic or detached pointers may reject capture; listeners still run on the node.
      }
      options.onscrub?.(true);
    }
    event.preventDefault();
    stepTo(travel);
  }

  function up(event: PointerEvent) {
    if (event.pointerId !== pointer) return;
    pointer = null;
    if (dragging) {
      dragging = false;
      options.onscrub?.(false);
      return;
    }
    if (event.pointerType === 'mouse' && event.type === 'pointerup' && !isDisabled()) {
      node.focus();
      node.select();
    }
  }

  function lostCapture(event: PointerEvent) {
    if (event.pointerId === pointer) endScrub();
  }

  function findTouch(list: TouchList): Touch | null {
    for (let i = 0; i < list.length; i++) if (list[i].identifier === touchId) return list[i];
    return null;
  }

  function touchStart(event: TouchEvent) {
    clearHold();
    if (event.touches.length !== 1 || isDisabled() || document.activeElement === node) {
      if (touchDragging) endScrub();
      touchId = null;
      return;
    }
    const touch = event.touches[0];
    touchId = touch.identifier;
    startX = touch.clientX;
    startY = touch.clientY;
    start = node.value;
    applied = 0;
    touchDragging = false;
    holdTimer = setTimeout(() => {
      holdTimer = undefined;
      if (touchId === null || isDisabled() || document.activeElement === node) return;
      touchDragging = true;
      options.onscrub?.(true);
      navigator.vibrate?.(10);
    }, TOUCH_HOLD_MS);
  }

  function touchMove(event: TouchEvent) {
    if (touchId === null) return;
    const touch = findTouch(event.touches);
    if (!touch) return;
    if (isDisabled()) {
      endScrub();
      return;
    }
    if (!touchDragging) {
      // Moving before the hold threshold means the user is scrolling the page; step aside immediately.
      if (Math.hypot(touch.clientX - startX, touch.clientY - startY) >= TOUCH_SLOP) {
        clearHold();
        touchId = null;
      }
      return;
    }
    event.preventDefault();
    stepTo(startY - touch.clientY);
  }

  function touchEnd(event: TouchEvent) {
    if (touchId === null || !findTouch(event.changedTouches)) return;
    clearHold();
    touchId = null;
    if (touchDragging) {
      if (event.cancelable) event.preventDefault();
      touchDragging = false;
      options.onscrub?.(false);
    }
  }

  function contextMenu(event: MouseEvent) {
    if (dragging || touchDragging) event.preventDefault();
  }

  function key(event: KeyboardEvent) {
    if (isDisabled() || (event.key !== 'ArrowUp' && event.key !== 'ArrowDown')) return;
    event.preventDefault();
    const delta = event.key === 'ArrowUp' ? 1 : -1;
    options.set(scrubbed(node.value, options.base(), delta, options), delta);
  }

  node.addEventListener('pointerdown', down);
  node.addEventListener('mousedown', mousedown);
  node.addEventListener('pointermove', move);
  node.addEventListener('pointerup', up);
  node.addEventListener('pointercancel', up);
  node.addEventListener('lostpointercapture', lostCapture);
  node.addEventListener('touchstart', touchStart, { passive: true });
  node.addEventListener('touchmove', touchMove, { passive: false });
  node.addEventListener('touchend', touchEnd);
  node.addEventListener('touchcancel', touchEnd);
  node.addEventListener('contextmenu', contextMenu);
  node.addEventListener('keydown', key);
  return {
    update(next: ScrubOptions) {
      options = next;
    },
    destroy() {
      endScrub();
      node.removeEventListener('pointerdown', down);
      node.removeEventListener('mousedown', mousedown);
      node.removeEventListener('pointermove', move);
      node.removeEventListener('pointerup', up);
      node.removeEventListener('pointercancel', up);
      node.removeEventListener('lostpointercapture', lostCapture);
      node.removeEventListener('touchstart', touchStart);
      node.removeEventListener('touchmove', touchMove);
      node.removeEventListener('touchend', touchEnd);
      node.removeEventListener('touchcancel', touchEnd);
      node.removeEventListener('contextmenu', contextMenu);
      node.removeEventListener('keydown', key);
    },
  };
}
