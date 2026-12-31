import { useBasket } from '../store/basket';

export function Toast() {
  const toast = useBasket((state) => state.toast);

  return (
    <div role="status" aria-live="polite">
      {toast && (
        <div className={toast.undo ? 'toast' : 'toast plain'} key={toast.id}>
          <span>{toast.text}</span>
          {toast.undo && (
            <button type="button" onClick={() => {
              toast.undo?.();
              useBasket.setState({ toast: null });
            }}>Undo</button>
          )}
        </div>
      )}
    </div>
  );
}
