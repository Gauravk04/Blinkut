import gsap from 'gsap';
import { ScrollTrigger } from 'gsap/ScrollTrigger';
import { useEffect, useLayoutEffect, useRef, useSyncExternalStore } from 'react';

gsap.registerPlugin(ScrollTrigger);
export { gsap, ScrollTrigger };

const REDUCED = window.matchMedia('(prefers-reduced-motion: reduce)');
const HOVER = window.matchMedia('(hover: hover) and (pointer: fine)');
const VIBRATION_MS = 8;
const PULL = 0.18;

export const prefersReducedMotion = () => REDUCED.matches;

export function useReducedMotion(): boolean {
  return useSyncExternalStore((notify) => {
    REDUCED.addEventListener('change', notify);
    return () => REDUCED.removeEventListener('change', notify);
  }, prefersReducedMotion);
}

/** A section heading that moves up into place as it scrolls in. */
export function useRise<T extends HTMLElement>() {
  const ref = useRef<T>(null);
  const reduced = useReducedMotion();
  useLayoutEffect(() => {
    if (reduced) {
      return;
    }
    const context = gsap.context(() => {
      gsap.from(ref.current, {
        y: 96, ease: 'none',
        scrollTrigger: { trigger: ref.current, start: 'top bottom', end: 'top 60%', scrub: true },
      });
    });
    return () => context.revert();
  }, [reduced]);
  return ref;
}

/** Leans a button slightly towards the cursor, on devices that have one. */
export function useMagnetic<T extends HTMLElement>() {
  const ref = useRef<T>(null);
  useEffect(() => {
    const element = ref.current;
    if (!element || !HOVER.matches || REDUCED.matches) {
      return;
    }
    const move = (event: PointerEvent) => {
      const box = element.getBoundingClientRect();
      element.style.setProperty('--mx', `${(event.clientX - box.left - box.width / 2) * PULL}px`);
      element.style.setProperty('--my', `${(event.clientY - box.top - box.height / 2) * PULL}px`);
    };
    const leave = () => {
      element.style.removeProperty('--mx');
      element.style.removeProperty('--my');
    };
    element.addEventListener('pointermove', move);
    element.addEventListener('pointerleave', leave);
    return () => {
      element.removeEventListener('pointermove', move);
      element.removeEventListener('pointerleave', leave);
    };
  }, []);
  return ref;
}

/** A short buzz on every tap of a control, where the device supports it. */
export function vibrateOnTaps(): () => void {
  const buzz = (event: PointerEvent) => {
    if (event.pointerType === 'touch' && (event.target as Element).closest('button, a')) {
      navigator.vibrate?.(VIBRATION_MS);
    }
  };
  document.addEventListener('pointerup', buzz);
  return () => document.removeEventListener('pointerup', buzz);
}

export function scrollToElement(id: string) {
  document.getElementById(id)?.scrollIntoView({ behavior: REDUCED.matches ? 'auto' : 'smooth' });
}

/** Sends a copy of a product picture in an arc to the basket button, then bumps the button. */
export function flyToBasket(from: Element | null, imageUrl: string) {
  const target = document.getElementById('basket-button');
  if (!from || !target || REDUCED.matches) {
    return;
  }
  const start = from.getBoundingClientRect();
  const end = target.getBoundingClientRect();
  const size = Math.min(start.width, start.height, 200);
  const copy = document.createElement('img');
  copy.src = imageUrl;
  copy.alt = '';
  copy.className = 'flying';
  Object.assign(copy.style, {
    left: `${start.left + start.width / 2 - size / 2}px`,
    top: `${start.top + start.height / 2 - size / 2}px`,
    width: `${size}px`,
    height: `${size}px`,
  });
  document.body.append(copy);
  const dx = end.left + end.width / 2 - (start.left + start.width / 2);
  const dy = end.top + end.height / 2 - (start.top + start.height / 2);
  copy.animate(
    [
      { transform: 'translate(0, 0) scale(1) rotate(0deg)' },
      { transform: `translate(${dx * 0.4}px, ${Math.min(dy, 0) - 120}px) scale(.7) rotate(120deg)`, offset: 0.5 },
      { transform: `translate(${dx}px, ${dy}px) scale(.15) rotate(300deg)` },
    ],
    { duration: 700, easing: 'cubic-bezier(.4,0,.6,1)' },
  ).onfinish = () => {
    copy.remove();
    gsap.fromTo(target, { scale: 1.25 }, { scale: 1, duration: 0.6, ease: 'elastic.out(1, .35)', clearProps: 'scale' });
  };
}
