import { BRAND, ETA_MINUTES } from '../config';
import { scrollToElement, useMagnetic, useRise } from '../lib/motion';

export function Closing() {
  const heading = useRise<HTMLHeadingElement>();
  const button = useMagnetic<HTMLButtonElement>();

  return (
    <>
      <section className="closing wrap">
        <h2 className="headline" ref={heading}>Hungry now? It could be here in {ETA_MINUTES} minutes.</h2>
        <button type="button" className="button" ref={button} onClick={() => scrollToElement('popular')}>
          Fill your basket
        </button>
      </section>
      <footer className="footer">
        <div className="wrap">
          <span className="wordmark">{BRAND}</span>
          <span>Groceries in {ETA_MINUTES} minutes</span>
          <button type="button" className="nav-link" onClick={() => scrollToElement('story')}>Back to top</button>
        </div>
      </footer>
    </>
  );
}
