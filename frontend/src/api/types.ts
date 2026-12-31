export const THEMES = ['orange', 'pink', 'lime'] as const;
export const MODELS = ['can', 'donut', 'bottle'] as const;
export type Theme = (typeof THEMES)[number];
export type Model = (typeof MODELS)[number];
export type Collection = 'featured' | 'popular';

export interface Product {
  id: string; slug: string; name: string; description: string;
  pricePaise: number; unit: string;
  imageUrl: string; theme: Theme;
  model?: Model;
  displayWord?: string;
  inStock: boolean; maxPerOrder: number;
}
export interface BasketLine { productId: string; quantity: number }
export interface Basket { id: string; lines: BasketLine[]; totalPaise: number }
/** The server words the order and says how far it is, so the website holds no rules about statuses. */
export interface Order {
  id: string;
  status: string;
  totalPaise: number; etaMinutes: number;
  title: string; message: string;
  isSuccess: boolean;
  /** Nothing more will change. */
  isFinal: boolean;
}
export interface DeliveryEstimate { serviceable: boolean; etaMinutes: number }
export interface ApiErrorBody { code: string; message: string; fields?: Record<string, string> }

export class ApiError extends Error {
  constructor(
    readonly code: string,
    message: string,
    readonly status = 0,
    readonly fields?: Record<string, string>,
  ) {
    super(message);
  }
}

export interface Api {
  products(collection: Collection): Promise<Product[]>;
  deliveryEstimate(pincode: string): Promise<DeliveryEstimate>;
  createBasket(): Promise<Basket>;
  getBasket(id: string): Promise<Basket>;
  setItem(basketId: string, productId: string, quantity: number): Promise<Basket>;
  placeOrder(basketId: string, addressId: string, idempotencyKey: string): Promise<Order>;
  getOrder(id: string): Promise<Order>;
  /** Calls back on each status or ETA change; returns a function that stops listening. */
  watchOrder(id: string, onChange: (order: Order) => void): () => void;
}
