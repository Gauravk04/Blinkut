import { API_BASE_URL, REQUEST_TIMEOUT_MS } from '../config';
import { ApiError, MODELS, THEMES } from './types';
import type { Api, ApiErrorBody, Basket, DeliveryEstimate, Order, Product } from './types';

const OFFLINE_MESSAGE = 'You are offline. Check your connection and try again.';
const UNREACHABLE_MESSAGE = 'We could not reach the store. Try again.';

interface Options { method?: 'GET' | 'POST' | 'PUT'; body?: unknown; headers?: Record<string, string> }

async function send<T>(path: string, { method = 'GET', body, headers }: Options): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`${API_BASE_URL}${path}`, {
      method,
      credentials: 'include',
      headers: { ...(body === undefined ? {} : { 'Content-Type': 'application/json' }), ...headers },
      body: body === undefined ? undefined : JSON.stringify(body),
      signal: AbortSignal.timeout(REQUEST_TIMEOUT_MS),
    });
  } catch {
    throw navigator.onLine
      ? new ApiError('UNREACHABLE', UNREACHABLE_MESSAGE)
      : new ApiError('OFFLINE', OFFLINE_MESSAGE);
  }
  if (!response.ok) {
    const error = (await response.json().catch(() => null)) as ApiErrorBody | null;
    throw new ApiError(
      error?.code ?? 'SERVER_ERROR', error?.message ?? UNREACHABLE_MESSAGE, response.status, error?.fields);
  }
  try {
    return (await response.json()) as T;
  } catch {
    throw new ApiError('SERVER_ERROR', UNREACHABLE_MESSAGE, response.status);
  }
}

/** GET requests are retried once; nothing else is ever retried automatically. */
async function get<T>(path: string): Promise<T> {
  try {
    return await send<T>(path, {});
  } catch (error) {
    if (error instanceof ApiError && (error.status === 0 || error.status >= 500)) {
      return send<T>(path, {});
    }
    throw error;
  }
}

/** Unknown themes and models from the server fall back to orange and the still picture. */
function normalise(product: Product): Product {
  return {
    ...product,
    // the API may be on this site (a path) or on another (a full address)
    imageUrl: new URL(product.imageUrl, new URL(API_BASE_URL, window.location.origin)).href,
    displayWord: product.displayWord ?? undefined,
    theme: THEMES.find((theme) => theme === product.theme) ?? 'orange',
    model: MODELS.find((model) => model === product.model),
  };
}

export const httpApi: Api = {
  products: async (collection) =>
    (await get<Product[]>(`/products?collection=${collection}`)).map(normalise),
  deliveryEstimate: (pincode) =>
    get<DeliveryEstimate>(`/delivery-estimate?pincode=${encodeURIComponent(pincode)}`),
  createBasket: () => send<Basket>('/baskets', { method: 'POST' }),
  getBasket: (id) => get<Basket>(`/baskets/${encodeURIComponent(id)}`),
  setItem: (basketId, productId, quantity) =>
    send<Basket>(`/baskets/${encodeURIComponent(basketId)}/items/${encodeURIComponent(productId)}`,
      { method: 'PUT', body: { quantity } }),
  placeOrder: (basketId, addressId, idempotencyKey) =>
    send<Order>('/orders',
      { method: 'POST', body: { basketId, addressId }, headers: { 'Idempotency-Key': idempotencyKey } }),
  getOrder: (id) => get<Order>(`/orders/${encodeURIComponent(id)}`),
  watchOrder: (id, onChange) => {
    const events = new EventSource(
      `${API_BASE_URL}/orders/${encodeURIComponent(id)}/events`, { withCredentials: true });
    events.onmessage = (event) => {
      const order = JSON.parse(event.data) as Order;
      if (order.isFinal) {
        events.close();
      }
      onChange(order);
    };
    return () => events.close();
  },
};
