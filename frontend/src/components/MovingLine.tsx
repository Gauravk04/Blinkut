import { Fragment, useLayoutEffect, useRef } from 'react';
import { gsap, useReducedMotion } from '../lib/motion';

const ITEMS = [
  { word: 'Fruit', picture: 'oranges' },
  { word: 'Snacks', picture: 'donut' },
  { word: 'Drinks', picture: 'can' },
  { word: 'Berries', picture: 'strawberries' },
  { word: 'Greens', picture: 'avocado' },
];

export function MovingLine() {
  const root = useRef<HTMLDivElement>(null);
  const reduced = useReducedMotion();

  useLayoutEffect(() => {
    if (reduced) {
      return;
    }
    const context = gsap.context(() => {
      const scrollTrigger = { trigger: root.current, start: 'top bottom', end: 'bottom top', scrub: true };
      const track = root.current!.firstElementChild as HTMLElement;
      gsap.to(track, { x: () => Math.min(0, window.innerWidth - track.scrollWidth), ease: 'none',
        scrollTrigger: { ...scrollTrigger, invalidateOnRefresh: true } });
      gsap.fromTo('img', { rotate: -60 }, { rotate: 60, ease: 'none', scrollTrigger });
    }, root);
    return () => context.revert();
  }, [reduced]);

  return (
    <div className="line" ref={root}>
      <p className="line-track">
        {ITEMS.map(({ word, picture }) => (
          <Fragment key={word}>
            <span>{word}</span>
            <img src={`/images/${picture}.webp`} alt="" />
          </Fragment>
        ))}
      </p>
    </div>
  );
}
