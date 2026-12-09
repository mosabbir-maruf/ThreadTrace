import http from 'k6/http';
import { check } from 'k6';
import encoding from 'k6/encoding';

export const options = {
  vus: 5,
  iterations: 50,
  thresholds: {
    checks: ['rate==1.0'],
  },
};

const BASE_URL = __ENV.BASE_URL || 'http://app:8080';
const BRAND_A_AUTH = 'Basic ' + encoding.b64encode('brand_a:threadtrace-demo');
const BRAND_B_ID = __ENV.BRAND_B_ID || '22222222-2222-2222-2222-222222222222';
const BRAND_B_LOT_ID = __ENV.BRAND_B_LOT_ID || '70000000-0000-0000-0000-000000000099';
const PASSPORT_CODE = __ENV.PASSPORT_CODE || 'PP-DEMO-001';

export default function () {
  const crossLot = http.get(`${BASE_URL}/api/v1/lots/${BRAND_B_LOT_ID}`, {
    headers: { Authorization: BRAND_A_AUTH, 'X-Brand-Id': BRAND_B_ID },
  });
  check(crossLot, {
    'cross-brand lot refused with 404': (r) => r.status === 404,
  });

  const crossPassport = http.get(`${BASE_URL}/api/v1/passports/${PASSPORT_CODE}`, {
    headers: { Authorization: BRAND_A_AUTH, 'X-Brand-Id': BRAND_B_ID },
  });
  check(crossPassport, {
    'cross-brand passport refused with 404': (r) => r.status === 404,
  });

  const adminAttempt = http.post(
    `${BASE_URL}/api/v1/admin/config/claim-types`,
    JSON.stringify({ code: 'UNAUTH', name: 'Unauth', publicLabel: 'Unauth' }),
    {
      headers: {
        Authorization: BRAND_A_AUTH,
        'Content-Type': 'application/json',
      },
    }
  );
  check(adminAttempt, {
    'brand user denied admin config with 403': (r) => r.status === 403,
  });
}
