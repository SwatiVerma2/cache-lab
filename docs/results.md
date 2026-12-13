# Results

Every run uses the same machine (a MacBook running the app, MySQL, Redis and k6 together), so compare runs
with each other, not with production numbers.

## Product page: `GET /api/v1/products/{id}`

k6 script: `load/01-product-page.js` (50 virtual users, 50 s, 80% of traffic on the 1,000 most popular products)

| Run | Lesson | req/s | avg | p95 | p99 | errors | MySQL SELECTs/s | MySQL statements/s |
|---|---|---|---|---|---|---|---|---|
| MySQL only (baseline) | 1.5 | 14,388 | 2.63 ms | 5.38 ms | 13.88 ms | 0.00% | 14,388 | 86,330 |
| Redis cache-aside | 1.11 | | | | | | | |

### Notes
- 1.5: 719,419 requests in 50 s, max 306 ms. Exactly 1 SELECT per page view (SELECTs/s = req/s), and 6 MySQL
  statements per page (the SELECT plus read-only transaction housekeeping). With 80% of traffic on 1,000 products,
  each popular product was fetched from MySQL ~575 times in 50 s: repeated work a cache should remove.
