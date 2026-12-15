// k6 load test for Quarry's /search endpoint.
// Each virtual user loops with no think time, picking a random SciFact test query,
// so this measures maximum throughput at a fixed concurrency (a closed-loop test).
//
//   k6 run -e BASE=http://localhost:8080 -e VUS=10 -e DURATION=30s -e MODE=keyword loadtest/search.js
import http from 'k6/http';
import { check } from 'k6';
import { SharedArray } from 'k6/data';

const queries = new SharedArray('queries', () => JSON.parse(open('./queries.json')));
const BASE = __ENV.BASE || 'http://localhost:8080';
const MODE = __ENV.MODE || 'keyword';

export const options = {
  vus: Number(__ENV.VUS || 1),
  duration: __ENV.DURATION || '30s',
  summaryTrendStats: ['min', 'med', 'avg', 'p(90)', 'p(99)', 'max'],
  thresholds: { checks: ['rate==1.0'] },
};

export default function () {
  const q = queries[Math.floor(Math.random() * queries.length)];
  const res = http.get(`${BASE}/search?q=${encodeURIComponent(q)}&k=10&mode=${MODE}`);
  check(res, { 'status is 200': (r) => r.status === 200 });
}
