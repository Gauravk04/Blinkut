# Blinkut web

The shopper site: a 3D product story, popular products, a delivery countdown and a basket.
React 19, TypeScript, Vite, Three.js 0.170, GSAP ScrollTrigger, Zustand and plain CSS.

## Run

```sh
cd frontend
npm install
npm run dev        # http://localhost:5173
npm run build      # type check and production build into dist/
npm run preview    # serve the build
```

## Settings

Copy `.env.example` to `.env.local` to change them. Restart the dev server afterwards.

| Variable | Default | Meaning |
|---|---|---|
| `VITE_USE_MOCKS` | `true` | Sample data inside the browser, no server needed |
| `VITE_API_BASE_URL` | `http://localhost:8080/api/v1` | The API, when mocks are off |
| `VITE_DEFAULT_ADDRESS_ID` | `default` | Sent with an order until there is an address book |

## Seeing the rare states on mocks

Add `?scenario=` to the address: `soldout`, `empty`, `error`, `refuse` (the server rejects a basket
change) or `price` (a price changes at checkout). PIN codes 411001 to 411062 are deliverable.

## Switching to a real API

Set `VITE_USE_MOCKS=false` and `VITE_API_BASE_URL`. No code changes. **The backend in this repository
does not serve this API yet.** It needs:

| Method | Path | Body or answer |
|---|---|---|
| GET | `/products?collection=featured\|popular` | `Product[]` |
| GET | `/delivery-estimate?pincode=` | `{ serviceable, etaMinutes }` |
| POST | `/baskets` | `Basket` |
| GET | `/baskets/{id}` | `Basket` |
| PUT | `/baskets/{id}/items/{productId}` | `{ quantity }`, 0 removes; returns `Basket` |
| POST | `/orders` | `{ basketId, addressId }` with `Idempotency-Key`; returns `Order` |
| GET | `/orders/{id}` | `Order` |
| GET | `/orders/{id}/events` | Server-sent events, each an `Order` |

Types are in [src/api/types.ts](src/api/types.ts). Money is in paise. Errors are
`{ code, message, fields? }`; the message is shown to the shopper. Use the code `PRICE_CHANGED` when a
price changed at checkout. Sign-in is a secure, HTTP-only cookie, so the server must allow this site's
origin with credentials.

## Product pictures

The files in `public/images` are rendered from the same 3D models as the hero. After changing a model,
run `npm run dev`, open `http://localhost:5173/stills.html`, click each picture to save it and replace
the file.

## Layout

| Folder | Holds |
|---|---|
| `src/styles` | `tokens.css` (the design system) and `site.css` |
| `src/api` | Types, the HTTP client and the mocks |
| `src/store` | The basket |
| `src/three` | The hero scene and the models, all built in code |
| `src/components` | The page sections and controls |
| `src/lib` | Money formatting and motion helpers |

## Not finished or not tested

- There are no automated frontend tests. The flows were checked by hand-written browser scripts.
- Checked in Chrome on an Apple M2 (60 fps while scrolling). Not checked on Safari, Firefox, a real
  phone or a slow device, so the lower-resolution and give-up steps have not been triggered.
- Live order status needs the real API; mocks only return the placed order.
- The reference zip in the brief was not supplied, so look and motion follow the written specification.
