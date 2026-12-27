# Results

Every run uses the same machine (a MacBook running the app, MySQL, Redis and k6 together), so compare runs
with each other, not with production numbers.

## Product page: `GET /api/v1/products/{id}`

k6 script: `load/01-product-page.js` (50 virtual users, 50 s, 80% of traffic on the 1,000 most popular products)

| Run | Lesson | req/s | avg | p95 | p99 | errors | Cache hit ratio | MySQL SELECTs/s | MySQL statements/s |
|---|---|---|---|---|---|---|---|---|---|
| MySQL only (baseline) | 1.5 | 14,388 | 2.63 ms | 5.38 ms | 13.88 ms | 0.00% | – | 14,388 | 86,330 |
| Redis, 10 MB LRU limit | 1.10 | | | | | | | 4,124 | 24,749 |
| Redis, cold cache (empty at start) | 1.11 | 30,818 | | | | 0 interrupted, thresholds ✓ | 93.8% | 1,908 | 11,452 |
| Redis, warm cache (run again right after) | 1.11 | 38,259 | | | | 0 interrupted, thresholds ✓ | 99.8% | 87 | 526 |

### Notes
- 1.5: 719,419 requests in 50 s, max 306 ms. Exactly 1 SELECT per page view (SELECTs/s = req/s), and 6 MySQL
  statements per page (the SELECT plus read-only transaction housekeeping). With 80% of traffic on 1,000 products,
  each popular product was fetched from MySQL ~575 times in 50 s: repeated work a cache should remove.
- 1.10: `maxmemory 10mb` + `volatile-lru`. 16,279 products fit; 189,943 keys evicted; all 1,000 popular products
  stayed cached, only 154 of 1,000 unpopular ones did. SELECTs ≈ misses (206,243), and misses − keys kept ≈ evictions.
- 1.11 cold: drawer 1 flushed first, no memory limit. 1,540,886 requests in 50 s (2.1× the baseline).
  Hits 1,445,447 + misses 95,439 = exactly the request count; SELECTs (95,441) = misses, so every miss cost one
  query and every hit cost none. 95,441 × 6 ≈ 572,640 statements: hits sent no transaction housekeeping either.
- 1.11 warm: started right after the cold run. 1,912,961 requests in 50 s (2.7× the baseline). MySQL SELECTs fell
  from 14,388/s to 87/s (−99.4%). The 4,478 misses are roughly the products the cold run never touched
  (100,000 − 95,439 ≈ 4,561).
- Latency (avg, p95, p99) for the 1.11 runs: to be copied from the k6 summary.

## Cache stampede on one hot product (phase 4)

k6 script: `load/02-stampede.js` (50 readers on product 42 for 30 s; its price changes every 2 s, and each change deletes the key)

| Run | Lesson | Price updates (key deletes) | Misses | Misses per delete | MySQL SELECTs | read p95 | read p99 |
|---|---|---|---|---|---|---|---|
| No protection | 4.1 | | | | | | |
| With a Redis lock | 4.2 | | | | | | |

### Notes
- Misses per delete = misses ÷ price updates. Each miss is one MySQL SELECT for the same row.
- MySQL SELECTs ≈ misses + price updates, because every update also reads the row back once.
