# Load test report

| Measure | Result |
|---|---|
| Target | https://reduce-valves-promotes-thee.trycloudflare.com |
| Run at | 2026-12-27T12:05:54.975Z |
| Stock / users / peak rate | 200 / 1000 / 100 per second for 1m |
| Requests | 8312 |
| Requests per second (average, including ramp) | 91.9 |
| p95 latency | 240 ms |
| Error rate (unexpected responses) | 0.00% |
| Confirmed orders | 200 |
| **Oversell** | **0** |
| Sold-out answers (409) | 2053 |
| Shed answers (429) | 0 |
| Iterations not started (load generator too slow) | 28 |

## Where this ran

- The whole stack ran on one laptop (8 cores, 16 GB, with 4 cores and 8 GB given to Docker),
  published through a temporary Cloudflare tunnel. The address above stops working when the tunnel does.
- k6 ran on the same laptop, so it competed with the services it was measuring.
- This is a modest rate, not the limit of the system. In earlier local tests, 300 to 500 buyers at
  once on a single product mostly got 429 and the database connection pool ran out.

## Database check after the run

| What | Result |
|---|---|
| Stock left (on hand / reserved) | 0 / 0 |
| Confirmed orders / units | 200 / 200 |
| Cancelled orders, units released and sold again | 16 / 16 |
