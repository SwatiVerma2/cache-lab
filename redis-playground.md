# Redis playground

Hands-on `redis-cli` exercises, one section per lesson. Type each command yourself and compare with the expected output.

Our project uses **Redis database 1** (`-n 1`) so it never mixes with anything else in your local Redis.
Tests will use database 15.

---

## Lesson 1.2: first commands

Open a terminal and connect to database 1:

```bash
redis-cli -n 1
```

The prompt becomes `127.0.0.1:6379[1]>`. The `[1]` tells you which database you are in.

### 1. Is Redis alive?
```
PING
```
Expected: `PONG`

### 2. Store and read a value (a string)
```
SET store:product:v1:99 '{"id":99,"name":"Red shoes","price":1299}'
GET store:product:v1:99
```
Expected: `OK`, then the same JSON back.
Redis doesn't understand JSON. To Redis it's just a string. Our Java code will turn objects into JSON and back.

### 3. Does a key exist? Delete it
```
EXISTS store:product:v1:99
DEL store:product:v1:99
EXISTS store:product:v1:99
GET store:product:v1:99
```
Expected: `1`, `1` (one key deleted), `0`, `(nil)`.
`(nil)` is what a **cache miss** looks like.

### 4. TTL: a key that deletes itself
```
SET store:product:v1:99 '{"id":99,"price":1299}' EX 30
TTL store:product:v1:99
```
Expected: `OK`, then a number like `28`: the seconds left.
Run `TTL` again a few times and watch it count down. After 30 seconds:
```
GET store:product:v1:99
TTL store:product:v1:99
```
Expected: `(nil)` and `-2` (the key no longer exists).

### 5. Change or remove a TTL
```
SET store:product:v1:7 '{"id":7}'
TTL store:product:v1:7
EXPIRE store:product:v1:7 600
TTL store:product:v1:7
PERSIST store:product:v1:7
TTL store:product:v1:7
```
Expected: `-1` (no TTL, lives forever), then about `600`, then `-1` again.

**TTL cheat sheet:** a positive number = seconds left, `-1` = no expiry, `-2` = key doesn't exist.

### 6. Why the colons in key names?
`store:product:v1:99` reads as *app : entity : version : id*.
- You can always **build** the key from a product id, so an update can find and delete it.
- `v1` lets us change the JSON format later: new code reads `v2` keys, and old `v1` keys simply expire.
- GUI tools (RedisInsight) show colon-separated keys as folders.

### 7. Finding keys: `KEYS` vs `SCAN`
```
SET store:product:v1:1 a
SET store:product:v1:2 b
SET store:product:v1:3 c
KEYS store:product:*
SCAN 0 MATCH store:product:* COUNT 100
```
Both list the keys, but:
- `KEYS` looks at **every key in one go**. Redis runs one command at a time, so on a production server with millions of keys this freezes Redis for everyone. **Never use it in production.**
- `SCAN` walks through the keys in small batches, returning a cursor so you can continue. Use this one.

### 8. How is the cache doing?
```
INFO stats
```
Look for `keyspace_hits` and `keyspace_misses`. Every `GET` that found a value is a hit; every `(nil)` is a miss.
Hit ratio = hits ÷ (hits + misses). We'll watch this number in lesson 1.7.

### 9. Clean up
```
FLUSHDB
DBSIZE
```
`FLUSHDB` empties **only the current database** (1). Expected: `OK`, then `0`.
Never use `FLUSHALL`: it empties every database in Redis.

---

## Lesson 1.10: LRU eviction (giving Redis a memory limit)

Run these in `redis-cli` (no `-n`: memory settings belong to the whole Redis server, not one drawer).

### 1. Look at the current settings
```
CONFIG GET maxmemory
CONFIG GET maxmemory-policy
CONFIG GET maxmemory-samples
INFO memory
```
Expected: `maxmemory 0` (no limit), `noeviction`, `5`, and `used_memory_human` around 1.5M.
With no limit, Redis just keeps growing until the machine runs out of memory.

### 2. Set a 10 MB limit and an LRU policy
```
CONFIG SET maxmemory 10mb
CONFIG SET maxmemory-policy volatile-lru
```
One cached product takes about 500 bytes, so 10 MB holds roughly 16,000 of our 100,000 products.

Why `volatile-lru` and not `allkeys-lru`?
- `allkeys-lru`: any key can be evicted. Right for a Redis used **only** as a cache.
- `volatile-lru`: only keys **with a TTL** can be evicted. Your local Redis also holds another app's key in drawer 0 with no TTL; nobody reads it, so `allkeys-lru` would evict it early. All our cache keys have a TTL, so for them both policies behave the same.

### 3. Fill Redis beyond the limit (terminal 2, app running)
```
cd ~/Desktop/cache-lab/load && ./run.sh 01-product-page.js
./check-lru.sh
```
Look at `evicted_keys` (above 0 means LRU did its job) and compare how many popular vs unpopular products are still cached.

### 4. Put the settings back
```
CONFIG SET maxmemory 0
CONFIG SET maxmemory-policy noeviction
```
`CONFIG SET` changes the running Redis only. It isn't saved to the config file, so a Redis restart also brings back the old settings.

---

# Phase 2: Redis commands in real features

## Lesson 2.1: `MGET`, many keys in one round trip

Run in `redis-cli -n 1` (or Redis Insight's CLI after `SELECT 1`).

```
SET demo:a "apple" EX 300
SET demo:b "banana" EX 300
MGET demo:a demo:missing demo:b
```
Expected:
```
1) "apple"
2) (nil)
3) "banana"
```
- One answer per key, **in the same order** as the keys you asked for.
- A missing key gives `(nil)` in its slot; the other keys still come back.
- `MSET demo:c "cherry" demo:d "date"` stores many keys at once, but it **can't set a TTL**. That's why the app
  stores many products with a pipeline of `SET ... EX` commands instead.

Clean up:
```
DEL demo:a demo:b demo:c demo:d
```
