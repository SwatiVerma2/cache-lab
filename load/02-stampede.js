// Lesson 4.1: see a cache stampede happen on one hot product.
// Run through ./run.sh so MySQL's counters and the app's hit/miss counters are measured too:
//   cd ~/Desktop/cache-lab/load && ./run.sh 02-stampede.js
//
// Two groups of virtual users run at the same time:
//   readers: 50 shoppers keep opening the same product (the hot key).
//   writer : every 2 seconds an admin changes that product's price. Cache-aside deletes the key on every
//            change, so each change empties the cache for the hot key, which is one of the stampede triggers.
// Misses per price change = how many readers went to MySQL for the same row at the same moment.

import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';
import exec from 'k6/execution';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const HOT_PRODUCT_ID = __ENV.PRODUCT_ID || 42;
const PRODUCT_URL = `${BASE_URL}/api/v1/products/${HOT_PRODUCT_ID}`;

// The writer switches between these two prices, so every update really changes the row.
const PRICE_A = 4999.00;
const PRICE_B = 5999.00;

// Shows up in the k6 summary as "price_updates": the number of times the hot key was deleted.
const priceUpdates = new Counter('price_updates');

export const options = {
    scenarios: {
        readers: {
            executor: 'constant-vus',     // 50 users, each looping as fast as it can
            vus: 50,
            duration: '30s',
            exec: 'reader',
        },
        writer: {
            executor: 'constant-arrival-rate',  // exactly 1 update every 2 s, however long each one takes
            rate: 1,
            timeUnit: '2s',
            duration: '30s',
            preAllocatedVUs: 1,
            exec: 'writer',
        },
    },
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
    thresholds: {
        http_req_failed: ['rate<0.01'],
    },
};

// Runs once before the test: remember the product's real price so teardown can put it back.
export function setup() {
    const res = http.get(PRODUCT_URL);
    if (res.status !== 200) {
        throw new Error(`Product ${HOT_PRODUCT_ID} not found (HTTP ${res.status}). Is the app running with data loaded?`);
    }
    return { originalPrice: res.json('data.price') };
}

export function reader() {
    const res = http.get(PRODUCT_URL, { tags: { name: 'GET hot product' } });
    check(res, { 'read: status is 200': (r) => r.status === 200 });
}

export function writer() {
    // Iteration 0, 1, 2, 3 … of this scenario → A, B, A, B …
    const price = exec.scenario.iterationInTest % 2 === 0 ? PRICE_A : PRICE_B;
    const res = http.put(`${PRODUCT_URL}/price`, JSON.stringify({ price }), {
        headers: { 'Content-Type': 'application/json' },
        tags: { name: 'PUT hot product price' },
    });
    if (check(res, { 'update: status is 200': (r) => r.status === 200 })) {
        priceUpdates.add(1);
    }
}

// Runs once after the test: restore the original price.
export function teardown(data) {
    http.put(`${PRODUCT_URL}/price`, JSON.stringify({ price: data.originalPrice }), {
        headers: { 'Content-Type': 'application/json' },
    });
}
