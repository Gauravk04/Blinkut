import { useLayoutEffect, useRef, useState } from 'react';
import { ETA_MINUTES } from '../config';
import { gsap, useReducedMotion, useRise } from '../lib/motion';

const ROAD = 'M40 170 C220 40 360 40 520 120 S840 230 960 130 S1100 50 1160 90';
const STEPS = [{ name: 'Packed', at: 0.08 }, { name: 'On the way', at: 0.4 }, { name: 'Delivered', at: 0.99 }];
const PARCEL = ['can', 'donut', 'strawberries'];

export function DeliveryCountdown() {
  const inner = useRef<HTMLDivElement>(null);
  const road = useRef<SVGPathElement>(null);
  const reveal = useRef<SVGRectElement>(null);
  const parcel = useRef<SVGGElement>(null);
  const heading = useRise<HTMLHeadingElement>();
  const reduced = useReducedMotion();
  const [travelled, setTravelled] = useState(0);
  const minutes = Math.ceil(ETA_MINUTES * (1 - travelled));

  useLayoutEffect(() => {
    const move = (t: number) => {
      const path = road.current!;
      const point = path.getPointAtLength(path.getTotalLength() * t);
      parcel.current!.setAttribute('transform', `translate(${point.x} ${point.y})`);
      reveal.current!.setAttribute('width', String(point.x));
      setTravelled(t);
    };
    move(reduced ? 1 : 0); // without motion, show the finished trip
    if (reduced) {
      return;
    }
    const context = gsap.context(() => {
      const state = { t: 0 };
      gsap.to(state, {
        t: 1, ease: 'none',
        scrollTrigger: { trigger: inner.current, start: 'top top', end: '+=200%', pin: true, scrub: 0.4 },
        onUpdate: () => move(state.t),
      });
    });
    return () => context.revert();
  }, [reduced]);

  return (
    <section className="delivery on-ink" id="delivery" aria-labelledby="delivery-heading">
      <div className="delivery-inner" ref={inner}>
        <div className="wrap delivery-content">
          <h2 className="headline" id="delivery-heading" ref={heading}>From our shelf to your door</h2>
          <p className="count-row">
            <span className="count-number">{minutes}</span>
            <span className="headline">
              {minutes === 0 ? 'Knock knock' : minutes === 1 ? 'minute to go' : 'minutes to go'}
            </span>
          </p>
          <svg className="road" viewBox="0 0 1200 240" aria-hidden="true">
            <clipPath id="driven"><rect ref={reveal} x="0" y="0" width="0" height="240" /></clipPath>
            <path className="base" d={ROAD} ref={road} />
            <path className="done" d={ROAD} clipPath="url(#driven)" />
            <g ref={parcel}>
              {PARCEL.map((name, i) => (
                <image key={name} href={`/images/${name}.webp`} x={-70 + i * 36} y={-84 + (i % 2) * 12} width="80" height="80" />
              ))}
            </g>
          </svg>
          <ol className="steps">
            {STEPS.map((step) => (
              <li key={step.name} className={reduced || travelled >= step.at ? 'lit' : undefined}>{step.name}</li>
            ))}
          </ol>
        </div>
      </div>
    </section>
  );
}
