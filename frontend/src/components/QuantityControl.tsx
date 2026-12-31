import { useRef } from 'react';
import type { Product } from '../api';
import { flyToBasket } from '../lib/motion';
import { useBasket } from '../store/basket';

interface Props {
  product: Product;
  /** The picture that flies to the basket; defaults to the control itself. */
  picture?: () => Element | null;
  onAdd?: () => void;
}

const Sign = ({ plus }: { plus?: boolean }) => (
  <svg width="20" height="20" viewBox="0 0 20 20" aria-hidden="true">
    <path d={plus ? 'M3 10h14M10 3v14' : 'M3 10h14'} stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" />
  </svg>
);

export function QuantityControl({ product, picture, onAdd }: Props) {
  const quantity = useBasket((state) => state.quantities[product.id] ?? 0);
  const setQuantity = useBasket((state) => state.setQuantity);
  const say = useBasket((state) => state.say);
  const root = useRef<HTMLDivElement>(null);
  const previous = useRef(quantity);
  const direction = useRef<'up' | 'down'>('up');
  if (previous.current !== quantity) {
    direction.current = quantity > previous.current ? 'up' : 'down';
    previous.current = quantity;
  }

  if (!product.inStock) {
    return <span className="sold-out" aria-disabled="true">Out of stock</span>;
  }

  const change = (next: number) => {
    const added = next > quantity;
    setQuantity(product, next);
    say(`${product.name} ${added ? 'added' : 'removed'}`, () => setQuantity(product, quantity));
    if (added) {
      flyToBasket(picture?.() ?? root.current, product.imageUrl);
      onAdd?.();
    }
  };

  return (
    <div className="quantity" ref={root} role="group" aria-label={`Quantity of ${product.name}`}>
      {quantity > 0 && (
        <>
          <button type="button" className="icon-button" aria-label={`Remove one ${product.name}`} onClick={() => change(quantity - 1)}>
            <Sign />
          </button>
          <output aria-live="polite">
            <span key={quantity} className={direction.current}>{quantity}</span>
          </output>
        </>
      )}
      <button type="button" className="icon-button" aria-label={`Add ${product.name}`}
        disabled={quantity >= product.maxPerOrder} onClick={() => change(quantity + 1)}>
        <Sign plus />
      </button>
    </div>
  );
}
