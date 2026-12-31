import { useLayoutEffect, useRef } from 'react';
import type { Product } from '../api';
import { gsap, ScrollTrigger, useReducedMotion, useRise } from '../lib/motion';
import { ProductCard } from './ProductCard';

const SKELETONS = 4;

interface Props {
  products: Product[] | null;
  error: string | null;
  retry(): void;
}

export function Popular({ products, error, retry }: Props) {
  const heading = useRise<HTMLHeadingElement>();
  const grid = useRef<HTMLUListElement>(null);
  const reduced = useReducedMotion();

  useLayoutEffect(() => {
    // the page is as tall as its products, so later triggers must be measured again
    ScrollTrigger.refresh();
    if (reduced || !products?.length) {
      return;
    }
    const context = gsap.context(() => {
      gsap.utils.toArray<HTMLElement>('.card-art').forEach((art) => {
        gsap.from(art, {
          y: 160, scale: 0.6, rotate: 14, ease: 'none',
          scrollTrigger: { trigger: art.parentElement, start: 'top bottom', end: 'top 55%', scrub: true },
        });
      });
    }, grid);
    return () => context.revert();
  }, [products, reduced]);

  return (
    <section className="section wrap" id="popular" aria-labelledby="popular-heading">
      <h2 className="headline" id="popular-heading" ref={heading}>Popular near you</h2>
      {error ? (
        <div className="notice" role="alert">
          <p className="title">{error}</p>
          <button type="button" className="button" onClick={retry}>Try again</button>
        </div>
      ) : products?.length === 0 ? (
        <p className="notice title">Nothing is in stock near you right now. Check back soon.</p>
      ) : (
        <ul className="grid" ref={grid} aria-busy={!products}>
          {products
            ? products.map((product) => <ProductCard key={product.id} product={product} />)
            : Array.from({ length: SKELETONS }, (_, i) => <li key={i} className="card skeleton" />)}
        </ul>
      )}
    </section>
  );
}
