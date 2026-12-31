import { ETA_MINUTES } from '../config';
import { ApiError } from './types';
import type { Api, Basket, BasketLine, Order, Product } from './types';

/** Add ?scenario=… to the address to see the states that real data rarely shows. */
const SCENARIOS = ['soldout', 'error', 'empty', 'price', 'refuse'] as const;
type Scenario = (typeof SCENARIOS)[number];
const requested = new URLSearchParams(window.location.search).get('scenario');
const scenario: Scenario | undefined = SCENARIOS.find((name) => name === requested);

const LATENCY_MS = 250;
const PRICE_RISE_PAISE = 500;
const SERVICEABLE_PINCODES = { from: 411001, to: 411062 };

const product = (
  id: string, name: string, pricePaise: number, unit: string, theme: Product['theme'], image: string,
  extra: Partial<Product> = {},
): Product => ({
  id, slug: id, name, pricePaise, unit, theme, description: '', imageUrl: `/images/${image}.webp`,
  inStock: true, maxPerOrder: 10, ...extra,
});

const featured: Product[] = [
  product('sparkling-orange', 'Sparkling orange', 6000, '300 ml', 'orange', 'can', {
    model: 'can', displayWord: 'Orange',
    description: 'Real orange juice with a light fizz. Comes to you ice cold.',
  }),
  product('strawberry-donut', 'Strawberry donut', 11000, '1 piece', 'pink', 'donut', {
    model: 'donut', displayWord: 'Donut',
    description: 'Soft dough, strawberry glaze and plenty of sprinkles.',
  }),
  product('cold-pressed-lime', 'Cold pressed lime', 9000, '250 ml', 'lime', 'bottle', {
    model: 'bottle', displayWord: 'Lime',
    description: 'Whole limes, pressed this morning. Sharp, green and fresh.',
  }),
];

const popular: Product[] = [
  product('strawberries', 'Strawberries', 12000, '200 g', 'pink', 'strawberries'),
  product('avocado', 'Avocado', 9500, '1 piece', 'lime', 'avocado'),
  product('oranges', 'Oranges', 8000, '4 pieces', 'orange', 'oranges'),
  { ...featured[2], name: 'Lime juice', model: undefined, displayWord: undefined },
];

const catalogue = new Map([...popular, ...featured].map((item) => [item.id, item]));

// The pretend server survives a reload, as a real one would.
const STORE_KEY = 'blinkut.mock-server';
const baskets = new Map<string, BasketLine[]>(
  JSON.parse(sessionStorage.getItem(STORE_KEY) ?? '[]') as [string, BasketLine[]][]);
const orders = new Map<string, Order>();
const orderByKey = new Map<string, Order>();
let priceRise = 0;

const wait = () => new Promise<void>((resolve) => setTimeout(resolve, LATENCY_MS));

function priced(id: string): Basket {
  const lines = baskets.get(id);
  if (!lines) {
    throw new ApiError('NOT_FOUND', 'That basket is no longer available.', 404);
  }
  const totalPaise = lines.reduce(
    (sum, line) => sum + (catalogue.get(line.productId)?.pricePaise ?? 0) * line.quantity, 0);
  return { id, lines: lines.map((line) => ({ ...line })), totalPaise: totalPaise + (lines.length ? priceRise : 0) };
}

const save = () => sessionStorage.setItem(STORE_KEY, JSON.stringify([...baskets]));

export const mockApi: Api = {
  async products(collection) {
    await wait();
    if (scenario === 'error') {
      throw new ApiError('SERVER_ERROR', 'The store is having trouble. Try again.', 500);
    }
    if (scenario === 'empty' && collection === 'popular') {
      return [];
    }
    const list = collection === 'featured' ? featured : popular;
    return list.map((item, index) => (scenario === 'soldout' && index === 0 ? { ...item, inStock: false } : item));
  },
  async deliveryEstimate(pincode) {
    await wait();
    const code = Number(pincode);
    return {
      serviceable: code >= SERVICEABLE_PINCODES.from && code <= SERVICEABLE_PINCODES.to,
      etaMinutes: ETA_MINUTES,
    };
  },
  async createBasket() {
    await wait();
    const id = crypto.randomUUID();
    baskets.set(id, []);
    save();
    return priced(id);
  },
  async getBasket(id) {
    await wait();
    return priced(id);
  },
  async setItem(basketId, productId, quantity) {
    await wait();
    if (scenario === 'refuse') {
      throw new ApiError('OUT_OF_STOCK', 'That just sold out, so your basket was not changed.', 409);
    }
    const lines = baskets.get(basketId) ?? [];
    const next = lines.filter((line) => line.productId !== productId);
    if (quantity > 0) {
      const at = lines.findIndex((line) => line.productId === productId);
      next.splice(at < 0 ? next.length : at, 0, { productId, quantity });
    }
    baskets.set(basketId, next);
    save();
    return priced(basketId);
  },
  async placeOrder(basketId, _addressId, idempotencyKey) {
    await wait();
    const earlier = orderByKey.get(idempotencyKey);
    if (earlier) {
      return earlier;
    }
    if (scenario === 'price' && priceRise === 0) {
      priceRise = PRICE_RISE_PAISE;
      throw new ApiError('PRICE_CHANGED', 'A price changed. Check the new total.', 409);
    }
    const order: Order = {
      id: crypto.randomUUID(), status: 'PLACED', totalPaise: priced(basketId).totalPaise, etaMinutes: ETA_MINUTES,
      title: 'Order placed', message: 'Payment received. We are packing your order.',
      isSuccess: true, isFinal: true,
    };
    orders.set(order.id, order);
    orderByKey.set(idempotencyKey, order);
    baskets.delete(basketId);
    save();
    return order;
  },
  async getOrder(id) {
    await wait();
    const order = orders.get(id);
    if (!order) {
      throw new ApiError('NOT_FOUND', 'Order not found.', 404);
    }
    return order;
  },
  watchOrder: () => () => undefined,
};
