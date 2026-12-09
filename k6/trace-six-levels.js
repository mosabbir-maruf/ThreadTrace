import http from 'k6/http';
import { check } from 'k6';
import encoding from 'k6/encoding';

export const options = {
  vus: __ENV.K6_VUS ? parseInt(__ENV.K6_VUS, 10) : 10,
  iterations: __ENV.K6_ITERATIONS ? parseInt(__ENV.K6_ITERATIONS, 10) : 200,
  thresholds: {
    http_req_failed: ['rate==0'],
    http_req_duration: ['p(95)<2000'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://app:8080';
const BRAND_ID = __ENV.BRAND_ID || '11111111-1111-1111-1111-111111111111';
const AUTH_HEADER = 'Basic ' + encoding.b64encode(__ENV.BASIC_AUTH || 'brand_a:threadtrace-demo');
const BACKWARD_LOTS = (__ENV.BACKWARD_LOT_IDS || '').split(',').filter(Boolean);
const FORWARD_LOTS = (__ENV.FORWARD_LOT_IDS || '').split(',').filter(Boolean);

export default function () {
  const idx = __ITER % BACKWARD_LOTS.length;
  const headers = {
    Authorization: AUTH_HEADER,
    'X-Brand-Id': BRAND_ID,
  };

  const backRes = http.get(
    `${BASE_URL}/api/v1/lots/${BACKWARD_LOTS[idx]}/trace?direction=backward&maxDepth=6`,
    { headers, tags: { direction: 'backward' } }
  );
  check(backRes, {
    'backward status 200': (r) => r.status === 200,
    'backward has paths': (r) => r.json('paths') && r.json('paths').length > 0,
  });

  const fwdIdx = __ITER % FORWARD_LOTS.length;
  const fwdRes = http.get(
    `${BASE_URL}/api/v1/lots/${FORWARD_LOTS[fwdIdx]}/trace?direction=forward&maxDepth=6`,
    { headers, tags: { direction: 'forward' } }
  );
  check(fwdRes, {
    'forward status 200': (r) => r.status === 200,
    'forward has paths': (r) => r.json('paths') && r.json('paths').length > 0,
  });
}
