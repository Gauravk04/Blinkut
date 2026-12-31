// A flash sale: many shoppers browse one store and try to buy a product with little stock.
// k6 run -e BASE_URL=https://your.domain load/flash-sale.js   (needs EVAL_MODE on the server)
import { check, sleep } from 'k6';
import exec from 'k6/execution';
import http from 'k6/http';
import { Counter, Rate } from 'k6/metrics';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const STOCK = Number(__ENV.STOCK || 500);
const USERS = Number(__ENV.USERS || 3000);
const RATE = Number(__ENV.RATE || 500); // requests started per second at the peak
const PEAK = __ENV.PEAK || '2m';
const BUY_SHARE = 0.3;
const MAX_VUS = Number(__ENV.MAX_VUS || 2000);
const ORDER_WAIT_SECONDS = 90; // covers a lost webhook, which the server settles after 60s
const ORDER_POLL_SECONDS = 1;
const FINISHED = new Set(['CONFIRMED', 'CANCELLED', 'REFUNDED']);
const REPORT = __ENV.REPORT || 'load/report.md';

const errors = new Rate('unexpected_responses');
const confirmed = new Counter('confirmed_orders');
const soldOut = new Counter('sold_out_responses');
const shed = new Counter('shed_responses');

// 409 (sold out) and 429 (shed) are correct answers during a sale.
http.setResponseCallback(http.expectedStatuses(200, 409, 429));

function ramp(peak, execName) {
  return {
    executor: 'ramping-arrival-rate',
    exec: execName,
    startRate: Math.ceil(peak / 10),
    timeUnit: '1s',
    preAllocatedVUs: Math.ceil(peak / 2),
    maxVUs: MAX_VUS,
    gracefulStop: `${ORDER_WAIT_SECONDS + 10}s`,
    stages: [
      { target: peak, duration: '30s' },
      { target: peak, duration: PEAK },
    ],
  };
}

export const options = {
  scenarios: {
    browse: ramp(Math.ceil(RATE * (1 - BUY_SHARE)), 'browse'),
    buy: ramp(Math.ceil(RATE * BUY_SHARE), 'buy'),
  },
  thresholds: {
    confirmed_orders: [`count<=${STOCK}`], // oversell
    unexpected_responses: ['rate<0.01'],
    http_req_duration: ['p(95)<1000'],
  },
};

export function setup() {
  const product = `load-${Date.now()}`;
  const response = http.post(`${BASE_URL}/api/eval/setup`,
    JSON.stringify({ store_id: 'load', product_id: product, stock: STOCK, users: USERS }),
    { headers: { 'Content-Type': 'application/json' }, timeout: '60s' });
  if (response.status !== 200) {
    exec.test.abort(`eval setup answered ${response.status}; is EVAL_MODE on?`);
  }
  return { product, users: response.json('users') };
}

function params(user, name, extra) {
  return {
    headers: { Authorization: `Bearer ${user.token}`, 'Content-Type': 'application/json', ...extra },
    tags: { name },
  };
}

function record(response, expected) {
  errors.add(!expected.includes(response.status));
  if (response.status === 429) {
    shed.add(1);
  }
}

function anyUser(data) {
  return data.users[Math.floor(Math.random() * data.users.length)];
}

export function browse(data) {
  const response = http.get(`${BASE_URL}/api/stores/load/products`, params(anyUser(data), 'catalog'));
  record(response, [200, 429]);
}

export function buy(data) {
  const user = anyUser(data);
  const reserved = http.post(`${BASE_URL}/api/cart/reserve`,
    JSON.stringify({ store_id: 'load', product_id: data.product, qty: 1 }), params(user, 'reserve'));
  record(reserved, [200, 409, 429]);
  if (reserved.status === 409) {
    soldOut.add(1);
  }
  if (reserved.status !== 200) {
    return;
  }
  const reservation = reserved.json('reservation_id');
  const order = http.post(`${BASE_URL}/api/checkout`, JSON.stringify({ reservation_id: reservation }),
    params(user, 'checkout', { 'Idempotency-Key': `load-${reservation}` }));
  record(order, [200, 429]);
  if (order.status === 200) {
    await_order(user, order.json('id'));
  }
}

function await_order(user, id) {
  for (let waited = 0; waited < ORDER_WAIT_SECONDS; waited += ORDER_POLL_SECONDS) {
    sleep(ORDER_POLL_SECONDS);
    const response = http.get(`${BASE_URL}/api/orders/${id}`, params(user, 'order'));
    record(response, [200, 429]);
    const status = response.status === 200 ? response.json('status') : null;
    if (FINISHED.has(status)) {
      if (status === 'CONFIRMED') {
        confirmed.add(1);
      }
      return;
    }
  }
  check(null, { 'order finished in time': () => false });
}

export function handleSummary(data) {
  const value = (metric, field) => data.metrics[metric]?.values[field] ?? 0;
  const sold = value('confirmed_orders', 'count');
  const report = `# Load test report

| Measure | Result |
|---|---|
| Target | ${BASE_URL} |
| Run at | ${new Date().toISOString()} |
| Stock / users / peak rate | ${STOCK} / ${USERS} / ${RATE} per second for ${PEAK} |
| Requests | ${value('http_reqs', 'count')} |
| Requests per second (average, including ramp) | ${value('http_reqs', 'rate').toFixed(1)} |
| p95 latency | ${value('http_req_duration', 'p(95)').toFixed(0)} ms |
| Error rate (unexpected responses) | ${(value('unexpected_responses', 'rate') * 100).toFixed(2)}% |
| Confirmed orders | ${sold} |
| **Oversell** | **${Math.max(0, sold - STOCK)}** |
| Sold-out answers (409) | ${value('sold_out_responses', 'count')} |
| Shed answers (429) | ${value('shed_responses', 'count')} |
| Iterations not started (load generator too slow) | ${value('dropped_iterations', 'count')} |
`;
  return { [REPORT]: report, stdout: report };
}
