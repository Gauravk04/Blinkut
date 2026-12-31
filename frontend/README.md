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
| `API_PROXY_TARGET` | `http://localhost:8080` | Where this site's server sends `/api` |
| `VITE_DEFAULT_ADDRESS_ID` | `default` | Sent with an order until there is an address book |

## With the backend

```sh
cd backend
make up           # the whole stack
make shop-stock   # puts 100 of each product on sale; needs eval mode
cd ../frontend
printf 'VITE_USE_MOCKS=false\nVITE_API_BASE_URL=/api/v1\n' > .env.local
npm run dev
```

Keep the API as a path (`/api/v1`): the site and API then share an address, which the session cookie
needs. The cookie is `Secure`; Chrome accepts it on `http://localhost`, but over plain HTTP on any
other address set `SECURE_COOKIE=false` on the storefront service, or use HTTPS.

## Seeing the rare states on mocks

Add `?scenario=` to the address: `soldout`, `empty`, `error`, `refuse` (the server rejects a basket
change) or `price` (a price changes at checkout). PIN codes 411001 to 411062 are deliverable.

## The API

Served by `backend/services/storefront-service`, through the gateway:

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
`{ code, message }`; the message is shown to the shopper. An `Order` carries the `title`, `message`,
`isSuccess` and `isFinal` the drawer shows, so the site holds no rules about order statuses. A shopper is
an anonymous session in a secure, HTTP-only cookie.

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
- Every product in a collection is loaded and drawn at once. A catalogue of hundreds needs categories,
  search and paging first.
- The reference zip in the brief was not supplied, so look and motion follow the written specification.
