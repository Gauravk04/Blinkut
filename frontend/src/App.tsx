import { useCallback, useEffect, useState, useSyncExternalStore } from 'react';
import { api, ApiError } from './api';
import type { Collection, Product } from './api';
import { BasketDrawer } from './components/BasketDrawer';
import { Closing } from './components/Closing';
import { DeliveryCountdown } from './components/DeliveryCountdown';
import { Header } from './components/Header';
import { MovingLine } from './components/MovingLine';
import { Popular } from './components/Popular';
import { Story } from './components/Story';
import { Toast } from './components/Toast';
import { ScrollTrigger, vibrateOnTaps } from './lib/motion';
import { useBasket } from './store/basket';

function useProducts(collection: Collection) {
  const [products, setProducts] = useState<Product[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const load = useCallback(async () => {
    setError(null);
    try {
      const loaded = await api.products(collection);
      useBasket.getState().register(loaded);
      setProducts(loaded);
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Products could not be loaded.');
    }
  }, [collection]);
  useEffect(() => {
    void load();
  }, [load]);
  return { products, error, retry: () => void load() };
}

const useOnline = () => useSyncExternalStore((notify) => {
  window.addEventListener('online', notify);
  window.addEventListener('offline', notify);
  return () => {
    window.removeEventListener('online', notify);
    window.removeEventListener('offline', notify);
  };
}, () => navigator.onLine);

export function App() {
  const featured = useProducts('featured');
  const popular = useProducts('popular');
  const isOnline = useOnline();
  const isOpen = useBasket((state) => state.isOpen);

  useEffect(() => {
    void useBasket.getState().restore();
    void document.fonts.ready.then(() => ScrollTrigger.refresh());
    return vibrateOnTaps();
  }, []);

  useEffect(() => {
    if (!isOnline) {
      useBasket.getState().say('You are offline');
    }
  }, [isOnline]);

  return (
    <>
      <Header />
      <main>
        <Story {...featured} />
        <MovingLine />
        <Popular {...popular} />
        <DeliveryCountdown />
        <Closing />
      </main>
      <BasketDrawer isOnline={isOnline} />
      {!isOpen && <Toast />}
    </>
  );
}
