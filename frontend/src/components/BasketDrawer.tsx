import { useEffect, useRef, useState } from 'react';
import { api, ApiError } from '../api';
import type { DeliveryEstimate, Order } from '../api';
import { DEFAULT_ADDRESS_ID, PINCODE_LENGTH } from '../config';
import { formatMoney } from '../lib/format';
import { useBasket } from '../store/basket';
import { QuantityControl } from './QuantityControl';
import { Toast } from './Toast';

type Step = 'idle' | 'placing' | 'placed' | 'confirm';

export function BasketDrawer({ isOnline }: { isOnline: boolean }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const opener = useRef<HTMLElement | null>(null);
  const orderKey = useRef<string | null>(null);
  const { isOpen, setOpen, quantities, products, totalPaise } = useBasket();
  const [step, setStep] = useState<Step>('idle');
  const [order, setOrder] = useState<Order | null>(null);
  const [problem, setProblem] = useState<string | null>(null);
  const [pincode, setPincode] = useState('');
  const [estimate, setEstimate] = useState<DeliveryEstimate | null>(null);
  const rows = Object.entries(quantities).filter(([id]) => products[id]);

  useEffect(() => {
    const element = dialog.current!;
    if (isOpen && !element.open) {
      opener.current = document.activeElement as HTMLElement;
      element.showModal();
    } else if (!isOpen && element.open) {
      element.close();
      opener.current?.focus();
    }
  }, [isOpen]);

  // A changed basket is a new order with a new idempotency key. Compared by content, because reading the
  // same basket again must keep the key.
  const contents = JSON.stringify(quantities);
  useEffect(() => {
    orderKey.current = null;
    setStep((current) => (current === 'confirm' ? 'idle' : current));
  }, [contents]);

  useEffect(() => {
    if (!order) {
      return;
    }
    return api.watchOrder(order.id, setOrder);
  }, [order?.id]);

  const close = () => {
    setOpen(false);
    if (step === 'placed') {
      setStep('idle');
      setOrder(null);
    }
  };

  const changePincode = async (value: string) => {
    const digits = value.replace(/\D/g, '').slice(0, PINCODE_LENGTH);
    setPincode(digits);
    setEstimate(null);
    setProblem(null);
    if (digits.length === PINCODE_LENGTH) {
      try {
        setEstimate(await api.deliveryEstimate(digits));
      } catch (error) {
        setProblem((error as ApiError).message);
      }
    }
  };

  const place = async () => {
    setProblem(null);
    setStep('placing');
    const basket = useBasket.getState();
    try {
      await basket.settled();
      // With a key already, this is a retry: the server may have the order and no longer the basket.
      if (orderKey.current === null) {
        const shown = basket.totalPaise;
        const current = await basket.refresh();
        if (step !== 'confirm' && shown !== null && current !== shown) {
          setStep('confirm');
          setProblem('A price changed. Check the new total.');
          return;
        }
        orderKey.current = crypto.randomUUID();
      }
      const placed = await api.placeOrder(await basket.basketId(), DEFAULT_ADDRESS_ID, orderKey.current);
      setOrder(placed);
      setStep('placed');
      basket.clear();
    } catch (error) {
      setProblem(error instanceof ApiError ? error.message : 'Your order could not be placed.');
      if (error instanceof ApiError && error.code === 'PRICE_CHANGED') {
        orderKey.current = null;
        await basket.refresh().catch(() => undefined);
        setStep('confirm');
      } else {
        setStep('idle'); // the key is kept, so trying again cannot order twice
      }
    }
  };

  const notDeliverable = estimate !== null && !estimate.serviceable;
  const canPlace = isOnline && step !== 'placing' && totalPaise !== null && estimate?.serviceable === true;

  return (
    <dialog ref={dialog} className="drawer" aria-label="Your basket" onClose={close}
      onClick={(event) => event.target === dialog.current && close()}>
      <div className="drawer-body">
        <div className="drawer-head">
          <h2 className="title">Your basket</h2>
          <button type="button" className="icon-button" aria-label="Close basket" onClick={close}>
            <svg width="20" height="20" viewBox="0 0 20 20" aria-hidden="true">
              <path d="M4 4l12 12M16 4L4 16" stroke="currentColor" strokeWidth="2.5" strokeLinecap="round" />
            </svg>
          </button>
        </div>

        {step === 'placed' && order ? (
          <div className="empty" role="status">
            {order.isSuccess && (
              <svg className="tick" viewBox="0 0 48 48" aria-hidden="true"><path d="M12 25l8 8 16-17" /></svg>
            )}
            <p className="title">{order.title}</p>
            <p>{order.message}</p>
            {order.isSuccess && (
              <p>{formatMoney(order.totalPaise)} and about {order.etaMinutes} minutes to your door.</p>
            )}
            <button type="button" className="button" onClick={close}>Keep shopping</button>
          </div>
        ) : rows.length === 0 ? (
          <div className="empty">
            <img src="/images/oranges.webp" alt="" />
            <p className="title">Your basket is empty</p>
            <p>Add something tasty and it will wait for you here.</p>
            <button type="button" className="button" onClick={close}>Browse products</button>
          </div>
        ) : (
          <>
            <ul className="drawer-rows">
              {rows.map(([id, quantity], i) => (
                <li className="row" key={id} style={{ '--i': i } as React.CSSProperties}>
                  <img src={products[id].imageUrl} alt="" />
                  <div>
                    <p className="label">{products[id].name}</p>
                    <p className="soft">{formatMoney(products[id].pricePaise * quantity)}</p>
                  </div>
                  <QuantityControl product={products[id]} />
                </li>
              ))}
            </ul>
            <div className="drawer-foot">
              <label className="pin">
                <span>PIN code</span>
                <input inputMode="numeric" autoComplete="postal-code" value={pincode} placeholder="411001"
                  onChange={(event) => void changePincode(event.target.value)} />
              </label>
              {estimate?.serviceable && <p className="message">Delivery in about {estimate.etaMinutes} minutes.</p>}
              {notDeliverable && <p className="message bad" role="alert">We do not deliver to this PIN code yet.</p>}
              {!estimate && <p className="message">Enter your PIN code to place the order.</p>}
              {!isOnline && <p className="message bad" role="alert">You are offline. Reconnect to order.</p>}
              {problem && <p className="message bad" role="alert">{problem}</p>}
              <p className="total">
                <span>Total</span>
                <span>{totalPaise === null ? 'Updating' : formatMoney(totalPaise)}</span>
              </p>
              <button type="button" className="button" disabled={!canPlace} onClick={() => void place()}>
                {step === 'placing' ? <><span className="spinner" aria-hidden="true" /> Placing order</>
                  : step === 'confirm' ? 'Confirm new total' : 'Place order'}
              </button>
            </div>
          </>
        )}
      </div>
      {isOpen && <Toast />}
    </dialog>
  );
}
