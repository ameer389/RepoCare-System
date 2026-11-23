/**
 * CareLink protocol behaviour through the real HTTP surface, with CareLink
 * replaced by the mock network. All payloads are synthetic.
 */
import { test, describe, before, after, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import qs from 'qs';
import {
  BLE_ENDPOINT, CLIENT_ID, DISCOVERY_EU, DISCOVERY_US, SSO_CONFIG_URL, SSO_HOST, TOKEN_URL,
  VALID_CHALLENGE, VALID_STATE, VALID_VERIFIER,
  call, careLinkData, careLinkPatientRoutes, combine, discoveryResponse, fakeJwt,
  installMockNetwork, makeSession, ssoConfigResponse, startBridge,
  type MockHandler, type MockNetwork, type MockResponse, type RunningBridge,
} from './helpers.js';

let bridge: RunningBridge;
let net: MockNetwork | undefined;

before(async () => { bridge = await startBridge(); });
after(async () => { await bridge.close(); });
afterEach(() => {
  if (net) assert.deepEqual(net.unmatched.map((r) => r.url), [], 'no request may escape the mock');
  net?.restore();
  net = undefined;
});

const SERVER_NOW = Date.UTC(2026, 10, 21, 10, 0, 0); // 2026-11-21T10:00:00Z

const oauthRoutes: MockHandler = (req) => {
  if (req.url === DISCOVERY_EU || req.url === DISCOVERY_US) return discoveryResponse();
  if (req.url === SSO_CONFIG_URL || req.url === SSO_CONFIG_URL.replace('.eu', '.com')) return ssoConfigResponse();
  return undefined;
};

function refreshRoute(res: (form: Record<string, unknown>) => MockResponse): MockHandler {
  return (req) => {
    if (req.method === 'POST' && req.url === TOKEN_URL && req.body.includes('grant_type=refresh_token')) {
      return res(qs.parse(req.body));
    }
    return undefined;
  };
}

function syncBody(over: Record<string, unknown> = {}) {
  return { username: 'synthetic.user', session: makeSession(), ...over };
}

// ---------------------------------------------------------------------------
describe('authorization URL', () => {
  test('is built from discovery + SSO config with the caller challenge and state', async () => {
    net = installMockNetwork(oauthRoutes);
    const r = await call(bridge.url, '/carelink/authorize-url', { body: { challenge: VALID_CHALLENGE, state: VALID_STATE } });
    assert.equal(r.status, 200, r.text);
    assert.equal(r.json.redirectScheme, 'com.medtronic.carepartner');

    const url = new URL(r.json.authorizeUrl);
    assert.equal(url.origin, `https://${SSO_HOST}`);
    assert.equal(url.pathname, '/authorize');
    const p = url.searchParams;
    assert.equal(p.get('code_challenge'), VALID_CHALLENGE, 'challenge forwarded verbatim');
    assert.equal(p.get('code_challenge_method'), 'S256');
    assert.equal(p.get('state'), VALID_STATE, 'state forwarded verbatim');
    assert.equal(p.get('client_id'), CLIENT_ID);
    assert.equal(p.get('response_type'), 'code');
    assert.equal(p.get('redirect_uri'), 'com.medtronic.carepartner:/sso');
    assert.equal(p.get('audience'), 'synthetic-audience');
    assert.ok(!r.text.includes(VALID_VERIFIER), 'the verifier is never involved here');

    // discovery pin is load-bearing
    assert.equal(net.requests[0]!.url, DISCOVERY_EU);
  });

  test('region US uses the US discovery host', async () => {
    net = installMockNetwork(oauthRoutes);
    const r = await call(bridge.url, '/carelink/authorize-url', {
      body: { challenge: VALID_CHALLENGE, state: VALID_STATE, region: 'US' },
    });
    assert.equal(r.status, 200);
    assert.equal(net.requests[0]!.url, DISCOVERY_US);
  });

  test('discovery without an Auth0 config is a classified BAD_RESPONSE', async () => {
    net = installMockNetwork((req) => (req.url === DISCOVERY_EU ? { status: 200, data: { CP: [{ region: 'EU' }] } } : undefined));
    const r = await call(bridge.url, '/carelink/authorize-url', { body: { challenge: VALID_CHALLENGE, state: VALID_STATE } });
    assert.equal(r.status, 502);
    assert.equal(r.json.error.code, 'CARELINK_BAD_RESPONSE');
  });
});

// ---------------------------------------------------------------------------
describe('code exchange', () => {
  test('posts the code + caller verifier and returns the COMPLETE session', async () => {
    let form: Record<string, unknown> = {};
    net = installMockNetwork(combine(oauthRoutes, (req) => {
      if (req.method === 'POST' && req.url === TOKEN_URL) {
        form = qs.parse(req.body);
        return { status: 200, data: { access_token: 'syn-access', refresh_token: 'syn-refresh', scope: 'openid offline_access' } };
      }
      return undefined;
    }));
    const r = await call(bridge.url, '/carelink/exchange', { body: { code: 'syn-code-1', verifier: VALID_VERIFIER } });
    assert.equal(r.status, 200, r.text);
    assert.equal(form['grant_type'], 'authorization_code');
    assert.equal(form['code'], 'syn-code-1');
    assert.equal(form['code_verifier'], VALID_VERIFIER);
    assert.equal(form['client_id'], CLIENT_ID);
    assert.equal(form['redirect_uri'], 'com.medtronic.carepartner:/sso');
    assert.equal(form['password'], undefined);
    assert.deepEqual(r.json, {
      session: {
        access_token: 'syn-access',
        refresh_token: 'syn-refresh',
        client_id: CLIENT_ID,
        token_url: TOKEN_URL,
        scope: 'openid offline_access',
        audience: 'synthetic-audience',
      },
    });
  });

  test('a rejected / expired code is AUTH_CODE_REJECTED, not retryable', async () => {
    net = installMockNetwork(combine(oauthRoutes, (req) =>
      req.url === TOKEN_URL ? { status: 403, data: { error: 'invalid_grant', error_description: 'syn-code-2 expired' } } : undefined));
    const r = await call(bridge.url, '/carelink/exchange', { body: { code: 'syn-code-2', verifier: VALID_VERIFIER } });
    assert.equal(r.status, 502);
    assert.equal(r.json.error.code, 'CARELINK_AUTH_CODE_REJECTED');
    assert.equal(r.json.error.retryable, false);
    assert.equal(r.json.session, null);
    assert.ok(!r.text.includes('syn-code-2'), 'provider text that echoes the code is dropped');
  });

  test('an incomplete token response is BAD_RESPONSE, never a half session', async () => {
    net = installMockNetwork(combine(oauthRoutes, (req) =>
      req.url === TOKEN_URL ? { status: 200, data: { access_token: 'only-access' } } : undefined));
    const r = await call(bridge.url, '/carelink/exchange', { body: { code: 'c', verifier: VALID_VERIFIER } });
    assert.equal(r.status, 502);
    assert.equal(r.json.error.code, 'CARELINK_BAD_RESPONSE');
    assert.ok(!r.text.includes('only-access'));
  });
});

// ---------------------------------------------------------------------------
describe('token refresh (/refresh)', () => {
  test('returns the updated complete session, preserving client/url/audience', async () => {
    let form: Record<string, unknown> = {};
    net = installMockNetwork(refreshRoute((f) => {
      form = f;
      return { status: 200, data: { access_token: 'new-access', refresh_token: 'new-refresh' } };
    }));
    const session = makeSession();
    const r = await call(bridge.url, '/carelink/refresh', { body: { session } });
    assert.equal(r.status, 200, r.text);
    assert.equal(form['refresh_token'], session.refresh_token);
    assert.equal(form['client_id'], CLIENT_ID);
    assert.deepEqual(r.json.session, { ...session, access_token: 'new-access', refresh_token: 'new-refresh' });
  });

  test('keeps the old refresh token when CareLink does not rotate it', async () => {
    net = installMockNetwork(refreshRoute(() => ({ status: 200, data: { access_token: 'new-access' } })));
    const session = makeSession();
    const r = await call(bridge.url, '/carelink/refresh', { body: { session } });
    assert.equal(r.json.session.refresh_token, session.refresh_token);
    assert.equal(r.json.session.access_token, 'new-access');
  });

  test('invalid_grant -> REAUTH_REQUIRED', async () => {
    net = installMockNetwork(refreshRoute(() => ({ status: 400, data: { error: 'invalid_grant' } })));
    const r = await call(bridge.url, '/carelink/refresh', { body: { session: makeSession() } });
    assert.equal(r.status, 502);
    assert.equal(r.json.error.code, 'CARELINK_REAUTH_REQUIRED');
    assert.equal(r.json.error.requiresReauth, true);
    assert.equal(r.json.error.retryable, false);
  });

  test('a 503 is TEMPORARY and retryable, not a reauth', async () => {
    net = installMockNetwork(refreshRoute(() => ({ status: 503, data: {} })));
    const r = await call(bridge.url, '/carelink/refresh', { body: { session: makeSession() } });
    assert.equal(r.json.error.code, 'CARELINK_TEMPORARY_ERROR');
    assert.equal(r.json.error.retryable, true);
    assert.equal(r.json.error.requiresReauth, false);
  });

  test('a 429 is RATE_LIMITED', async () => {
    net = installMockNetwork(refreshRoute(() => ({ status: 429, data: {} })));
    const r = await call(bridge.url, '/carelink/refresh', { body: { session: makeSession() } });
    assert.equal(r.json.error.code, 'CARELINK_RATE_LIMITED');
  });
});

// ---------------------------------------------------------------------------
describe('sync: retrieval, username, session handling', () => {
  test('a valid token syncs without refresh and returns session:null', async () => {
    const bodies: string[] = [];
    net = installMockNetwork(careLinkPatientRoutes(() => ({
      status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 120 }, { minutesAgo: 10, sg: 118 }] }),
    })));
    const r = await call(bridge.url, '/carelink/sync', { body: syncBody() });
    assert.equal(r.status, 200, r.text);
    assert.equal(r.json.sessionRefreshed, false);
    assert.equal(r.json.session, null);
    assert.equal(r.json.readingCount, 2);
    assert.equal(r.json.deviceFamily, 'NGP_BLE');
    assert.equal(r.json.upstreamStale, false);
    assert.ok(!net.requests.some((q) => q.url === TOKEN_URL), 'no refresh call');
    bodies.push(...net.requests.filter((q) => q.url === BLE_ENDPOINT).map((q) => q.body));
    assert.equal(bodies.length, 1);
  });

  test('the caller-supplied CareLink username is sent in the data request body', async () => {
    net = installMockNetwork(careLinkPatientRoutes(() => ({ status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [] }) })));
    await call(bridge.url, '/carelink/sync', { body: syncBody({ username: 'synthetic.user.42' }) });
    const ble = net.requests.find((q) => q.url === BLE_ENDPOINT)!;
    const sent = JSON.parse(ble.body);
    assert.equal(sent.username, 'synthetic.user.42');
    assert.equal(sent.role, 'patient');
    assert.ok(!('password' in sent));
  });

  test('a server-reported username takes precedence (proven vendored behaviour)', async () => {
    net = installMockNetwork((req) => {
      if (req.url.endsWith('/patient/users/me')) return { status: 200, data: { role: 'PATIENT', username: 'server.reported' } };
      return careLinkPatientRoutes(() => ({ status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [] }) }))(req);
    });
    await call(bridge.url, '/carelink/sync', { body: syncBody({ username: 'stored.user' }) });
    const ble = net.requests.find((q) => q.url === BLE_ENDPOINT)!;
    assert.equal(JSON.parse(ble.body).username, 'server.reported');
  });

  test('the request uses the caller access token as a bearer', async () => {
    const session = makeSession({ marker: 'BEARER' });
    net = installMockNetwork(careLinkPatientRoutes(() => ({ status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [] }) })));
    await call(bridge.url, '/carelink/sync', { body: syncBody({ session }) });
    for (const q of net.requests) assert.equal(q.headers['authorization'], `Bearer ${session.access_token}`);
  });

  test('an expired token is refreshed and the UPDATED session is returned', async () => {
    const expired = makeSession({ expired: true });
    const fresh = fakeJwt(3600, 'fresh');
    net = installMockNetwork(combine(
      refreshRoute(() => ({ status: 200, data: { access_token: fresh, refresh_token: 'rotated-refresh' } })),
      careLinkPatientRoutes((bearer) =>
        bearer === fresh ? { status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 101 }] }) } : { status: 401 }),
    ));
    const r = await call(bridge.url, '/carelink/sync', { body: syncBody({ session: expired }) });
    assert.equal(r.status, 200, r.text);
    assert.equal(r.json.sessionRefreshed, true);
    assert.deepEqual(r.json.session, { ...expired, access_token: fresh, refresh_token: 'rotated-refresh' });
    assert.equal(r.json.readingCount, 1);
  });

  test('a token CareLink invalidates early (401) triggers a forced refresh', async () => {
    const valid = makeSession({ marker: 'EARLY' });
    const fresh = fakeJwt(3600, 'fresh2');
    // Every CareLink data call 401s for the stale (not yet expired) token.
    net = installMockNetwork(combine(
      refreshRoute(() => ({ status: 200, data: { access_token: fresh } })),
      (req) => {
        const bearer = (req.headers['authorization'] ?? '').replace('Bearer ', '');
        if (bearer !== fresh) return { status: 401 };
        return careLinkPatientRoutes(() => ({ status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [] }) }))(req);
      },
    ));
    const r = await call(bridge.url, '/carelink/sync', { body: syncBody({ session: valid }) });
    assert.equal(r.status, 200, r.text);
    assert.equal(r.json.sessionRefreshed, true);
    assert.equal(r.json.session.access_token, fresh);
  });

  test('refresh succeeds but data fails: the new session is STILL returned with the error', async () => {
    const expired = makeSession({ expired: true });
    const fresh = fakeJwt(3600, 'fresh3');
    net = installMockNetwork(combine(
      refreshRoute(() => ({ status: 200, data: { access_token: fresh, refresh_token: 'rotated-but-data-failed' } })),
      (req) => (req.url.includes('minimed.eu/patient/') ? { status: 404 } : undefined),
    ));
    const r = await call(bridge.url, '/carelink/sync', { body: syncBody({ session: expired }) });
    assert.equal(r.status, 502);
    assert.equal(r.json.error.code, 'CARELINK_BAD_RESPONSE');
    assert.equal(r.json.sessionRefreshed, true);
    assert.equal(r.json.session.refresh_token, 'rotated-but-data-failed');
  });

  test('a permanently rejected refresh token -> REAUTH_REQUIRED, no session', async () => {
    net = installMockNetwork(refreshRoute(() => ({ status: 400, data: { error: 'invalid_grant' } })));
    const r = await call(bridge.url, '/carelink/sync', { body: syncBody({ session: makeSession({ expired: true }) }) });
    assert.equal(r.status, 502);
    assert.equal(r.json.error.code, 'CARELINK_REAUTH_REQUIRED');
    assert.equal(r.json.error.requiresReauth, true);
    assert.equal(r.json.session, null);
    assert.equal(r.json.sessionRefreshed, false);
  });

  test('the bridge never attempts a password login', async () => {
    net = installMockNetwork(refreshRoute(() => ({ status: 400, data: { error: 'invalid_grant' } })));
    await call(bridge.url, '/carelink/sync', { body: syncBody({ session: makeSession({ expired: true }) }) });
    for (const q of net.requests) {
      assert.ok(!q.body.includes('grant_type=password'));
      assert.ok(!/\/authorize\?/.test(q.url));
    }
  });
});

// ---------------------------------------------------------------------------
describe('sync: glucose normalization', () => {
  async function syncWith(data: Record<string, unknown> | null, over: Record<string, unknown> = {}) {
    net = installMockNetwork(careLinkPatientRoutes(() => ({ status: 200, data })));
    return call(bridge.url, '/carelink/sync', { body: syncBody(over) });
  }

  test('pump-local timestamps are converted to exact UTC (UTC+3 pump)', async () => {
    const r = await syncWith(careLinkData({
      serverNow: SERVER_NOW, pumpOffsetMinutes: 180,
      sgs: [{ minutesAgo: 5, sg: 140 }, { minutesAgo: 10, sg: 135 }, { minutesAgo: 15, sg: 130 }],
      trend: 'UP',
    }));
    assert.equal(r.status, 200, r.text);
    assert.deepEqual(r.json.readings, [
      { source: 'medtronic_carelink', sgv: 140, direction: 'SingleUp', recordedAt: '2026-11-21T09:55:00.000Z', sourceRecordId: `sg-${Date.UTC(2026, 10, 21, 9, 55)}` },
      { source: 'medtronic_carelink', sgv: 135, direction: null, recordedAt: '2026-11-21T09:50:00.000Z', sourceRecordId: `sg-${Date.UTC(2026, 10, 21, 9, 50)}` },
      { source: 'medtronic_carelink', sgv: 130, direction: null, recordedAt: '2026-11-21T09:45:00.000Z', sourceRecordId: `sg-${Date.UTC(2026, 10, 21, 9, 45)}` },
    ]);
    assert.equal(r.json.lastDeviceUpdateAt, '2026-11-21T09:59:00.000Z');
  });

  test('half-hour zones are exact (UTC+5:30 pump)', async () => {
    const r = await syncWith(careLinkData({ serverNow: SERVER_NOW, pumpOffsetMinutes: 330, sgs: [{ minutesAgo: 5, sg: 100 }] }));
    assert.equal(r.json.readings[0].recordedAt, '2026-11-21T09:55:00.000Z');
  });

  test('negative zones are exact (UTC-5 pump)', async () => {
    const r = await syncWith(careLinkData({ serverNow: SERVER_NOW, pumpOffsetMinutes: -300, sgs: [{ minutesAgo: 20, sg: 100 }] }));
    assert.equal(r.json.readings[0].recordedAt, '2026-11-21T09:40:00.000Z');
  });

  test('trend mapping: only the newest reading carries the CareLink trend', async () => {
    const cases: Array<[string, string | null]> = [
      ['UP_TRIPLE', 'TripleUp'], ['UP_DOUBLE', 'DoubleUp'], ['UP', 'SingleUp'], ['NONE', 'Flat'],
      ['DOWN', 'SingleDown'], ['DOWN_DOUBLE', 'DoubleDown'], ['DOWN_TRIPLE', 'TripleDown'], ['UNKNOWN_X', null],
    ];
    for (const [trend, expected] of cases) {
      const r = await syncWith(careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 100 }, { minutesAgo: 10, sg: 99 }], trend }));
      assert.equal(r.json.readings[0].direction, expected, trend);
      assert.equal(r.json.readings[1].direction, null, 'older readings never get an inferred trend');
      net?.restore(); net = undefined;
    }
  });

  test('sensor gaps (sg = 0) are dropped, not stored as zero', async () => {
    const r = await syncWith(careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 0 }, { minutesAgo: 10, sg: 104 }] }));
    assert.equal(r.json.readingCount, 1);
    assert.equal(r.json.readings[0].sgv, 104);
  });

  test('mmol/L payloads are converted to whole mg/dL', async () => {
    const r = await syncWith(careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 5.5 }], bgUnits: 'MMOL_L' }));
    assert.equal(r.json.readings[0].sgv, Math.round(5.5 * 18.0182));
  });

  test('sgvLimit keeps only the newest N readings', async () => {
    const sgs = Array.from({ length: 10 }, (_, i) => ({ minutesAgo: 5 * (i + 1), sg: 100 + i }));
    const r = await syncWith(careLinkData({ serverNow: SERVER_NOW, sgs }), { sgvLimit: 3 });
    assert.equal(r.json.readingCount, 3);
    assert.deepEqual(r.json.readings.map((x: { sgv: number }) => x.sgv), [100, 101, 102]);
  });

  test('an empty glucose list is a valid, empty, non-stale result', async () => {
    const r = await syncWith(careLinkData({ serverNow: SERVER_NOW, sgs: [] }));
    assert.equal(r.status, 200);
    assert.deepEqual(r.json.readings, []);
    assert.equal(r.json.upstreamStale, false);
  });

  test('stale CareLink data (>20 min) yields no readings and is flagged', async () => {
    const r = await syncWith(careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 30, sg: 100 }], lastUpdateMinutesAgo: 25 }));
    assert.equal(r.status, 200);
    assert.deepEqual(r.json.readings, []);
    assert.equal(r.json.upstreamStale, true);
  });

  test('malformed glucose payloads are BAD_RESPONSE, never a crash or fake data', async () => {
    const malformed: Array<Record<string, unknown> | null> = [
      null,
      { sgs: 'not-an-array', currentServerTime: SERVER_NOW, lastMedicalDeviceDataUpdateServerTime: SERVER_NOW },
      { ...careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 100 }] }), medicalDeviceFamily: undefined },
    ];
    for (const data of malformed) {
      const r = await syncWith(data);
      assert.ok(r.status === 502 || r.status === 200, `status ${r.status}`);
      if (r.status === 502) assert.equal(r.json.error.code, 'CARELINK_BAD_RESPONSE');
      else assert.deepEqual(r.json.readings, []);
      net?.restore(); net = undefined;
    }
  });

  test('entries with unusable values are dropped', async () => {
    const data = careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 100 }] });
    (data['sgs'] as Array<Record<string, unknown>>).push({ sg: 'NaN', datetime: 'garbage', kind: 'SG' });
    const r = await syncWith(data);
    assert.equal(r.status, 200, r.text);
    assert.equal(r.json.readingCount, 1);
  });

  test('source record ids are stable across repeated syncs', async () => {
    const data = careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 100 }, { minutesAgo: 10, sg: 101 }] });
    const a = await syncWith(data);
    net?.restore(); net = undefined;
    const b = await syncWith(data);
    assert.deepEqual(
      a.json.readings.map((x: { sourceRecordId: string }) => x.sourceRecordId),
      b.json.readings.map((x: { sourceRecordId: string }) => x.sourceRecordId),
    );
    for (const x of a.json.readings) assert.equal(x.sourceRecordId, `sg-${Date.parse(x.recordedAt)}`);
  });
});

// ---------------------------------------------------------------------------
describe('statelessness: independent concurrent requests', () => {
  test('two users syncing at once get only their own data and sessions', async () => {
    const sA = makeSession({ marker: 'USERA', expired: true });
    const sB = makeSession({ marker: 'USERB' });
    const freshA = fakeJwt(3600, 'freshA');
    const usernameByBearer = new Map<string, string>();

    net = installMockNetwork(combine(
      refreshRoute((f) => (f['refresh_token'] === sA.refresh_token
        ? { status: 200, data: { access_token: freshA, refresh_token: 'rotA' }, delayMs: 30 }
        : { status: 400, data: { error: 'invalid_grant' } })),
      (req) => {
        const bearer = (req.headers['authorization'] ?? '').replace('Bearer ', '');
        if (req.url === BLE_ENDPOINT) usernameByBearer.set(bearer, JSON.parse(req.body).username);
        return careLinkPatientRoutes((b) => {
          if (b === freshA) return { status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 111 }] }), delayMs: 20 };
          if (b === sB.access_token) return { status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [{ minutesAgo: 5, sg: 222 }, { minutesAgo: 10, sg: 221 }] }), delayMs: 5 };
          return { status: 401 };
        })(req);
      },
    ));

    const [a, b] = await Promise.all([
      call(bridge.url, '/carelink/sync', { body: { username: 'user.a', session: sA } }),
      call(bridge.url, '/carelink/sync', { body: { username: 'user.b', session: sB } }),
    ]);
    assert.equal(a.status, 200, a.text);
    assert.equal(b.status, 200, b.text);
    assert.deepEqual(a.json.readings.map((x: { sgv: number }) => x.sgv), [111]);
    assert.deepEqual(b.json.readings.map((x: { sgv: number }) => x.sgv), [222, 221]);
    assert.equal(a.json.session.refresh_token, 'rotA');
    assert.equal(b.json.session, null, "B's session was never touched");
    assert.equal(usernameByBearer.get(freshA), 'user.a');
    assert.equal(usernameByBearer.get(sB.access_token), 'user.b');
  });

  test('a later request does not see an earlier request’s refreshed session', async () => {
    const expired = makeSession({ marker: 'SEQ', expired: true });
    let refreshCalls = 0;
    const fresh = fakeJwt(3600, 'seq');
    net = installMockNetwork(combine(
      refreshRoute(() => { refreshCalls++; return { status: 200, data: { access_token: fresh } }; }),
      careLinkPatientRoutes(() => ({ status: 200, data: careLinkData({ serverNow: SERVER_NOW, sgs: [] }) })),
    ));
    await call(bridge.url, '/carelink/sync', { body: syncBody({ session: expired }) });
    await call(bridge.url, '/carelink/sync', { body: syncBody({ session: expired }) });
    assert.equal(refreshCalls, 2, 'the bridge kept no session between calls; each call refreshed its own');
  });
});
