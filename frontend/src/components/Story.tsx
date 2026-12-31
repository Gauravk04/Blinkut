import { useCallback, useLayoutEffect, useRef, useState } from 'react';
import type { PointerEvent } from 'react';
import type { Product } from '../api';
import { BRAND, ETA_MINUTES } from '../config';
import { formatMoney } from '../lib/format';
import { gsap, ScrollTrigger, useReducedMotion } from '../lib/motion';
import type { Hero } from '../three/createHero';
import HeroCanvas from './HeroCanvas';
import { QuantityControl } from './QuantityControl';

interface Props {
  products: Product[] | null;
  error: string | null;
  retry(): void;
}

export function Story({ products, error, retry }: Props) {
  const root = useRef<HTMLElement>(null);
  const stage = useRef<HTMLDivElement>(null);
  const hero = useRef<Hero | null>(null);
  const progress = useRef(0);
  const [active, setActive] = useState(0);
  const [mode, setMode] = useState<'loading' | 'live' | 'still'>('loading');
  const reduced = useReducedMotion();

  /** The one source of truth: everything on the stage is drawn from this number. */
  const apply = useCallback((value: number) => {
    progress.current = value;
    const element = stage.current;
    if (!element || !products?.length) {
      return;
    }
    if (hero.current) {
      hero.current.progress = value;
    }
    const styles = getComputedStyle(document.documentElement);
    const colours = products.map((p) => styles.getPropertyValue(`--${p.theme}`).trim());
    const from = Math.min(Math.floor(value), colours.length - 1);
    const to = Math.min(from + 1, colours.length - 1);
    element.style.background = gsap.utils.interpolate(colours[from], colours[to], value - from);

    element.querySelectorAll<HTMLElement>('[data-index]').forEach((node) => {
      const d = value - Number(node.dataset.index);
      const near = Math.abs(d) < 0.5;
      if (node.classList.contains('word')) {
        node.style.transform = `translateX(${-d * 130}vw)`;
      } else if (node.classList.contains('still')) {
        node.style.transform = `translateY(${-d * 100}vh)`;
      } else {
        node.style.opacity = String(gsap.utils.clamp(0, 1, 1.6 - Math.abs(d) * 3.2));
        node.style.translate = `0 ${-d * 32}px`;
        node.style.visibility = near ? 'visible' : 'hidden';
      }
    });
    setActive(Math.min(products.length - 1, Math.round(value)));
  }, [products]);

  useLayoutEffect(() => {
    apply(progress.current);
    if (reduced || !products?.length) {
      return;
    }
    const context = gsap.context(() => {
      const state = { value: 0 };
      gsap.to(state, {
        value: products.length - 1,
        ease: 'none',
        scrollTrigger: { trigger: root.current, start: 'top top', end: 'bottom bottom', scrub: 0.6 },
        onUpdate: () => apply(state.value),
      });
    }, root);
    ScrollTrigger.refresh();
    return () => context.revert();
  }, [apply, products, reduced, mode]);

  const onReady = useCallback((created: Hero) => {
    hero.current = created;
    created.progress = progress.current;
    setMode('live');
  }, []);
  const onFail = useCallback(() => {
    hero.current?.dispose();
    hero.current = null;
    setMode('still');
  }, []);

  const select = (index: number) => {
    if (index === active) {
      hero.current?.spin();
    } else if (reduced) {
      apply(index);
    } else if (root.current && products) {
      const top = root.current.offsetTop
        + (index / (products.length - 1)) * (root.current.offsetHeight - window.innerHeight);
      window.scrollTo({ top, behavior: 'smooth' });
    }
  };

  const look = (event: PointerEvent) => {
    if (event.pointerType !== 'mouse' || reduced) {
      return;
    }
    const box = event.currentTarget.getBoundingClientRect();
    hero.current?.look(((event.clientX - box.left) / box.width) * 2 - 1, ((event.clientY - box.top) / box.height) * 2 - 1);
  };

  return (
    <section className="story" id="story" ref={root} aria-label="Featured products">
      <div className="stage" ref={stage} onPointerMove={look} onPointerLeave={() => hero.current?.look(0, 0)}>
        <h1 className="sr">{BRAND}: groceries at your door in {ETA_MINUTES} minutes</h1>
        <div className="glow" />
        {products?.map((p, i) => (
          <span key={p.id} className="word" data-index={i} aria-hidden="true">{p.displayWord}</span>
        ))}
        {products && mode !== 'live' && (
          <div className="stills">
            {products.map((p, i) => <img key={p.id} className="still" data-index={i} src={p.imageUrl} alt="" />)}
          </div>
        )}
        {products && mode !== 'still' && (
          <HeroCanvas products={products} calm={reduced} onReady={onReady} onFail={onFail} />
        )}
        {products?.map((p, i) => (
          <div key={p.id} className="copy" data-index={i}>
            <h2 className="headline">{p.name}</h2>
            <p>{p.description}</p>
          </div>
        ))}
        {products?.map((p, i) => (
          <div key={p.id} className="buy" data-index={i}>
            <p className="price">{formatMoney(p.pricePaise)}<span className="sr"> for {p.unit}</span></p>
            <QuantityControl product={p} onAdd={() => hero.current?.spin()}
              picture={() => stage.current?.querySelector('.hero-canvas, .still') ?? null} />
          </div>
        ))}
        {products && (
          <div className="picker" role="group" aria-label="Choose a product">
            {products.map((p, i) => (
              <button key={p.id} type="button" className="thumb" aria-pressed={i === active}
                aria-label={`Show ${p.name}`} onClick={() => select(i)}>
                <img src={p.imageUrl} alt="" />
              </button>
            ))}
          </div>
        )}
        {!products && (
          <div className="stage-state" role="status">
            {error ? (
              <>
                <p className="title">{error}</p>
                <button type="button" className="button" onClick={retry}>Try again</button>
              </>
            ) : <p className="title skeleton">Loading today’s picks</p>}
          </div>
        )}
      </div>
    </section>
  );
}
