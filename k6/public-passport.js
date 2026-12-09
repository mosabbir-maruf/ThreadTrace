import http from 'k6/http';
import { check } from 'k6';

export const options = {
  vus: 10,
  iterations: 100,
  thresholds: {
    http_req_failed: ['rate==0'],
    http_req_duration: ['p(95)<2000'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://app:8080';
const PASSPORT_CODE = __ENV.PASSPORT_CODE || 'PP-DEMO-001';

export default function () {
  const html = http.get(`${BASE_URL}/p/${PASSPORT_CODE}`);
  check(html, {
    'html 200': (r) => r.status === 200,
    'html under 40KB': (r) => r.body && r.body.length < 40960,
  });

  const json = http.get(`${BASE_URL}/p/${PASSPORT_CODE}.json`);
  check(json, {
    'json 200': (r) => r.status === 200,
    'has etag': (r) => Boolean(r.headers['Etag'] || r.headers['ETag']),
  });

  const etag = json.headers['Etag'] || json.headers['ETag'];
  if (etag) {
    const notMod = http.get(`${BASE_URL}/p/${PASSPORT_CODE}.json`, {
      headers: { 'If-None-Match': etag },
    });
    check(notMod, {
      'etag 304': (r) => r.status === 304,
    });
  }
}
