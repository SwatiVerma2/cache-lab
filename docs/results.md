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

| Run | Lesson | Price updates (key deletes) | Misses | Loads from MySQL | MySQL loads per delete | MySQL SELECTs | read p95 | read p99 |
|---|---|---|---|---|---|---|---|---|
| No protection | 4.1 | | | | | | | |
| With a Redis lock | 4.2 | | | | | | | |

### Notes
- MySQL loads per delete = loads from MySQL ÷ price updates. Without the lock, every miss is a load.
- With the lock, misses stay high (every waiting request still missed first), but loads should be about 1 per delete.
- MySQL SELECTs ≈ misses + price updates, because every update also reads the row back once.

## Pre-warm after a restart (lesson 4.3)

k6 script: `load/01-product-page.js` (same as 1.11). Before each run: flush Redis drawer 1, restart the app,
wait for the log line `pre-warmed N products in X ms`, then run.

| Run | Lesson | Products pre-warmed | Warm-up time | Redis memory after warm-up | req/s | Cache hit ratio | Misses | MySQL SELECTs/s |
|---|---|---|---|---|---|---|---|---|
| Cold, no pre-warm | 1.11 | 0 | – | – | 30,818 | 93.8% | 95,439 | 1,908 |
| Pre-warm the popular products | 4.3 | 1,000 | | | | | | |
| Pre-warm everything | 4.3 | 100,000 | | | | | | |
| Warm (second run) | 1.11 | – | – | – | 38,259 | 99.8% | 4,478 | 87 |

### Notes
- Pre-warming 1,000 products can save at most ~1,000 misses in this test: each popular product misses only once
  in a cold run anyway. Most cold misses come from the 20% of traffic spread over all 100,000 products.
- Pre-warming everything should bring the cold run close to the warm one, at the cost of warm-up time and Redis memory.
  That trade-off is why real shops warm only what they know will be hot.

## Server memory in front of Redis (lesson 5.1, hot keys)

k6 script: `load/01-product-page.js`. Run it twice after a restart and use the second (warm) run, like 1.11 warm.

| Run | Lesson | req/s | p95 | p99 | Server memory hits | Redis hits | Misses | Redis commands/s | MySQL SELECTs/s |
|---|---|---|---|---|---|---|---|---|---|
| Redis only, warm | 1.11 | 38,259 | | | – | | 4,478 | | 87 |
| Server memory + Redis, warm | 5.1 | | | | | | | | |

### Notes
- Server memory keeps a product 5 s and at most 10,000 products. Popular products are read many times every 5 s,
  so most of their reads should never reach Redis: watch "Redis commands/s" drop.
- The 1.11 row has no Redis command count (run.sh didn't measure it then). For a fair comparison, check out the
  commit before 5.1, run warm once, and fill it in.
- Staleness: a price change on another server shows here only after this server's copy expires (≤ 5 s).
