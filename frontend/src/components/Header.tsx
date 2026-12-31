import { useEffect, useRef, useState } from 'react';
import type { MouseEvent } from 'react';
import { BRAND } from '../config';
import { scrollToElement, useMagnetic } from '../lib/motion';
import { countItems, useBasket } from '../store/basket';

type Tone = 'clear' | 'solid' | 'ink';

export function Header() {
  const [tone, setTone] = useState<Tone>('clear');
  const bar = useRef<HTMLDivElement>(null);
  const button = useMagnetic<HTMLButtonElement>();
  const count = useBasket(countItems);
  const setOpen = useBasket((state) => state.setOpen);

  useEffect(() => {
    const update = () => {
      const header = 80;
      const scrollable = document.documentElement.scrollHeight - window.innerHeight;
      if (bar.current) {
        bar.current.style.transform = `scaleX(${scrollable > 0 ? window.scrollY / scrollable : 0})`;
      }
      const story = document.getElementById('story')?.getBoundingClientRect();
      const delivery = document.getElementById('delivery')?.getBoundingClientRect();
      if (delivery && delivery.top < header / 2 && delivery.bottom > header / 2) {
        setTone('ink');
      } else {
        setTone(story && story.bottom > header ? 'clear' : 'solid');
      }
    };
    update();
    window.addEventListener('scroll', update, { passive: true });
    window.addEventListener('resize', update);
    return () => {
      window.removeEventListener('scroll', update);
      window.removeEventListener('resize', update);
    };
  }, []);

  const jump = (id: string) => (event: MouseEvent) => {
    event.preventDefault();
    scrollToElement(id);
  };

  return (
    <header className={`header ${tone}`}>
      <div className="progress" ref={bar} />
      <div className="wrap header-row">
        <a className="wordmark" href="#story" onClick={jump('story')}>{BRAND}</a>
        <nav aria-label="Main">
          <a className="nav-link" href="#popular" onClick={jump('popular')}>Popular</a>
          <a className="nav-link" href="#delivery" onClick={jump('delivery')}>Delivery</a>
          <button type="button" id="basket-button" ref={button} className="button" onClick={() => setOpen(true)}>
            Basket <span className="count">{count}</span>
          </button>
        </nav>
      </div>
    </header>
  );
}
