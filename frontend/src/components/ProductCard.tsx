import { useRef, useState } from 'react';
import type { Product, Theme } from '../api';
import { formatMoney } from '../lib/format';
import { useBasket } from '../store/basket';
import { QuantityControl } from './QuantityControl';

const INGREDIENTS: Record<Theme, [string, string]> = {
  orange: ['orange-slice', 'leaf'],
  pink: ['strawberry', 'leaf'],
  lime: ['lime-slice', 'leaf'],
};
const DOTS = 8;

export function ProductCard({ product }: { product: Product }) {
  const picture = useRef<HTMLImageElement>(null);
  const saved = useBasket((state) => state.hearts.includes(product.id));
  const toggleHeart = useBasket((state) => state.toggleHeart);
  const [burst, setBurst] = useState(0);
  const [left, right] = INGREDIENTS[product.theme];

  return (
    <li className={`card ${product.theme}`}>
      <div className="card-art">
        <img className="card-bit left" src={`/images/${left}.webp`} alt="" />
        <img className="card-bit right" src={`/images/${right}.webp`} alt="" />
        <img className="card-picture" ref={picture} src={product.imageUrl} alt="" />
      </div>
      <button type="button" className="icon-button heart" aria-pressed={saved} aria-label={`Save ${product.name}`}
        onClick={() => {
          toggleHeart(product.id);
          setBurst(saved ? 0 : burst + 1);
        }}>
        <svg viewBox="0 0 24 24" aria-hidden="true">
          <path d="M12 20s-8-4.9-8-10.6A4.4 4.4 0 0 1 12 6.7a4.4 4.4 0 0 1 8 2.7C20 15.1 12 20 12 20z" />
        </svg>
        {saved && burst > 0 && (
          <span className="burst" key={burst} aria-hidden="true">
            {Array.from({ length: DOTS }, (_, i) => (
              <i key={i} style={{ '--a': `${(360 / DOTS) * i}deg` } as React.CSSProperties} />
            ))}
          </span>
        )}
      </button>
      <div className="card-foot">
        <h3 className="title">{product.name}</h3>
        <div className="card-row">
          <p>{formatMoney(product.pricePaise)} for {product.unit}</p>
          <QuantityControl product={product} picture={() => picture.current} />
        </div>
      </div>
    </li>
  );
}
