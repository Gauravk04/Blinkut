import { create } from 'zustand';
import { api, ApiError } from '../api';
import type { Basket, Product } from '../api';
import { TOAST_MS } from '../config';

const BASKET_KEY = 'blinkut.basket';
const HEARTS_KEY = 'blinkut.hearts';

type Quantities = Record<string, number>;
export interface Toast { id: number; text: string; undo?: () => void }

interface State {
  products: Record<string, Product>;
  quantities: Quantities;
  /** The server's total; null while a change is on its way. */
  totalPaise: number | null;
  hearts: string[];
  toast: Toast | null;
  isOpen: boolean;
  register(products: Product[]): void;
  restore(): Promise<void>;
  setQuantity(product: Product, quantity: number): void;
  /** Reads the basket again and returns the server's total. */
  refresh(): Promise<number>;
  basketId(): Promise<string>;
  settled(): Promise<void>;
  clear(): void;
  toggleHeart(productId: string): void;
  say(text: string, undo?: () => void): void;
  setOpen(isOpen: boolean): void;
}

const read = (key: string) => {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
};
const write = (key: string, value: string | null) => {
  try {
    if (value === null) {
      localStorage.removeItem(key);
    } else {
      localStorage.setItem(key, value);
    }
  } catch {
    // private browsing: the basket lasts as long as the tab
  }
};

const toQuantities = (basket: Basket): Quantities =>
  Object.fromEntries(basket.lines.map((line) => [line.productId, line.quantity]));

const withQuantity = (quantities: Quantities, id: string, quantity: number): Quantities => {
  const next = { ...quantities };
  if (quantity > 0) {
    next[id] = quantity;
  } else {
    delete next[id];
  }
  return next;
};

let creating: Promise<string> | null = null;
let queue: Promise<void> = Promise.resolve();
let confirmed: Quantities = {};
let pending = 0;
let toastTimer = 0;
let toastCount = 0;

export const useBasket = create<State>((set, get) => {
  const accept = (basket: Basket) => {
    confirmed = toQuantities(basket);
    if (pending === 0) {
      set({ quantities: confirmed, totalPaise: basket.totalPaise });
    }
  };

  /** A basket the server no longer has (its session ran out) is forgotten; the next change starts one. */
  const forgetIfGone = (error: unknown) => {
    if (error instanceof ApiError && error.status === 404) {
      write(BASKET_KEY, null);
      confirmed = {};
      return true;
    }
    return false;
  };

  return {
    products: {},
    quantities: {},
    totalPaise: 0,
    hearts: JSON.parse(read(HEARTS_KEY) ?? '[]') as string[],
    toast: null,
    isOpen: false,

    register: (products) =>
      set((state) => ({
        // the first name seen wins, so the hero's name beats the shorter card name
        products: { ...Object.fromEntries(products.map((p) => [p.id, p])), ...state.products },
      })),

    async restore() {
      const id = read(BASKET_KEY);
      if (!id) {
        return;
      }
      try {
        accept(await api.getBasket(id));
      } catch (error) {
        if (!forgetIfGone(error) && error instanceof ApiError) {
          get().say(error.message);
        }
      }
    },

    basketId() {
      const id = read(BASKET_KEY);
      if (id) {
        return Promise.resolve(id);
      }
      creating ??= api.createBasket()
        .then((basket) => {
          write(BASKET_KEY, basket.id);
          return basket.id;
        })
        .finally(() => {
          creating = null;
        });
      return creating;
    },

    setQuantity(product, quantity) {
      const next = Math.max(0, Math.min(quantity, product.maxPerOrder));
      set((state) => ({ quantities: withQuantity(state.quantities, product.id, next), totalPaise: null }));
      pending++;
      // one request at a time, so answers cannot overtake each other
      queue = queue.then(async () => {
        try {
          const basket = await api.setItem(await get().basketId(), product.id, next);
          pending--;
          accept(basket);
        } catch (error) {
          pending--;
          const isGone = forgetIfGone(error);
          set((state) => ({
            quantities: withQuantity(state.quantities, product.id, confirmed[product.id] ?? 0),
          }));
          get().say(error instanceof ApiError ? error.message : 'Your basket could not be updated.');
          if (isGone) {
            set({ quantities: {}, totalPaise: 0 });
          } else if (pending === 0) {
            await get().refresh().catch(() => undefined);
          }
        }
      });
    },

    async refresh() {
      const basket = await api.getBasket(await get().basketId());
      accept(basket);
      return basket.totalPaise;
    },

    settled: () => queue,

    clear() {
      write(BASKET_KEY, null);
      confirmed = {};
      set({ quantities: {}, totalPaise: 0 });
    },

    toggleHeart(productId) {
      const hearts = get().hearts.includes(productId)
        ? get().hearts.filter((id) => id !== productId)
        : [...get().hearts, productId];
      write(HEARTS_KEY, JSON.stringify(hearts));
      set({ hearts });
    },

    say(text, undo) {
      window.clearTimeout(toastTimer);
      set({ toast: { id: ++toastCount, text, undo } });
      toastTimer = window.setTimeout(() => set({ toast: null }), TOAST_MS);
    },

    setOpen: (isOpen) => set({ isOpen }),
  };
});

export const countItems = (state: State) => Object.values(state.quantities).reduce((a, b) => a + b, 0);
