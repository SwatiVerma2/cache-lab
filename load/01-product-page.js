// Lesson 1.5: load test for GET /api/v1/products/{id}
// Run through ./run.sh so MySQL's query counters are measured too:
//   cd ~/Desktop/cache-lab/load && ./run.sh 01-product-page.js
//
// The SAME script is used again after Redis is added (lesson 1.11), so the numbers compare fairly.

import http from 'k6/http';
import { check } from 'k6';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';

const TOTAL_PRODUCTS = 100000;
const POPULAR_PRODUCTS = 1000;     // the "hot" products everyone looks at during a sale
const POPULAR_SHARE = 0.8;         // 80% of requests go to those 1,000 products

export const options = {
    // A flash sale: users arrive, stay busy, then leave.
    stages: [
        { duration: '10s', target: 50 },   // ramp up from 0 to 50 virtual users
        { duration: '30s', target: 50 },   // hold 50 users
        { duration: '10s', target: 0 },    // ramp down
    ],
    // Show p95 and p99 in the summary (k6 shows only up to p95 by default).
    summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
    // The test "fails" if more than 1% of requests fail or p95 goes above 500 ms.
    thresholds: {
        http_req_failed: ['rate<0.01'],
        http_req_duration: ['p(95)<500'],
    },
};

function randomInt(min, max) {
    return min + Math.floor(Math.random() * (max - min + 1));
}

// 80% of the time a popular product (1..1000), otherwise any product (1..100000).
function pickProductId() {
    return Math.random() < POPULAR_SHARE
        ? randomInt(1, POPULAR_PRODUCTS)
        : randomInt(1, TOTAL_PRODUCTS);
}

// Each virtual user runs this function in a loop, as fast as it can, until the test ends.
export default function () {
    const id = pickProductId();
    const res = http.get(`${BASE_URL}/api/v1/products/${id}`, {
        tags: { name: 'GET /api/v1/products/{id}' },   // group all ids under one name in the results
    });
    check(res, {
        'status is 200': (r) => r.status === 200,
    });
}
