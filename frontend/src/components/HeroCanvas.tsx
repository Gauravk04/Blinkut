import { useEffect, useRef } from 'react';
import type { Product } from '../api';
import type { Hero } from '../three/createHero';

interface Props {
  products: Product[];
  calm: boolean;
  onReady(hero: Hero): void;
  onFail(): void;
}

/** Loads the 3D module after first paint, so the page is usable before it arrives. */
export default function HeroCanvas({ products, calm, onReady, onFail }: Props) {
  const host = useRef<HTMLDivElement>(null);

  useEffect(() => {
    let hero: Hero | undefined;
    let cancelled = false;
    // a fresh canvas each time: a disposed renderer cannot use the old one again
    const canvas = document.createElement('canvas');
    canvas.className = 'hero-canvas';
    canvas.setAttribute('aria-hidden', 'true');
    host.current?.append(canvas);

    const frame = requestAnimationFrame(() => requestAnimationFrame(async () => {
      try {
        const { createHero } = await import('../three/createHero');
        if (cancelled) {
          return;
        }
        hero = createHero(canvas, { calm, products });
        hero.onSlow = onFail;
        onReady(hero);
        hero.intro();
      } catch (error) {
        console.warn('3D is unavailable, showing pictures instead', error);
        onFail();
      }
    }));

    return () => {
      cancelled = true;
      cancelAnimationFrame(frame);
      hero?.dispose();
      canvas.remove();
    };
  }, [products, calm, onReady, onFail]);

  return <div ref={host} className="stills" />;
}
