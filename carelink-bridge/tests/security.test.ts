/**
 * API & security behaviour. Offline: the axios mock rejects anything it was
 * not told about, so no test can reach CareLink.
 */
import { test, describe, before, after, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import { ConfigError, loadConfig, isLoopbackHost, MIN_SECRET_LENGTH } from '../src/config/env.js';
import { secretMatches } from '../src/api/auth.js';
import {
  TEST_SECRET, VALID_CHALLENGE, VALID_STATE, VALID_VERIFIER, TOKEN_URL,
  call, captureOutput, careLinkData, careLinkPatientRoutes, combine, discoveryResponse,
  installMockNetwork, makeSession, ssoConfigResponse, startBridge,
  DISCOVERY_EU, SSO_CONFIG_URL, type MockNetwork, type RunningBridge,
} from './helpers.js';

let bridge: RunningBridge;
let net: MockNetwork | undefined;

before(async () => { bridge = await startBridge(); });
after(async () => { await bridge.close(); });
afterEach(() => { net?.restore(); net = undefined; });

// ---------------------------------------------------------------------------
describe('configuration fails closed', () => {
  test('missing secret refuses to start', () => {
    assert.throws(() => loadConfig({}), ConfigError);
    assert.throws(() => loadConfig({ CARELINK_BRIDGE_SECRET: '   ' }), /CARELINK_BRIDGE_SECRET is required/);
  });

  test(`a secret shorter than ${MIN_SECRET_LENGTH} characters is refused`, () => {
    assert.throws(() => loadConfig({ CARELINK_BRIDGE_SECRET: 'short' }), /at least/);
  });

  test('defaults bind to 127.0.0.1', () => {
    const c = loadConfig({ CARELINK_BRIDGE_SECRET: TEST_SECRET });
    assert.equal(c.host, '127.0.0.1');
    assert.equal(c.defaults.region, 'EU');
  });

  test('a non-loopback bind requires explicit opt-in', () => {
    assert.throws(() => loadConfig({ CARELINK_BRIDGE_SECRET: TEST_SECRET, CARELINK_BRIDGE_HOST: '0.0.0.0' }), /loopback/);
    const c = loadConfig({
      CARELINK_BRIDGE_SECRET: TEST_SECRET, CARELINK_BRIDGE_HOST: '10.0.0.5', CARELINK_BRIDGE_ALLOW_NON_LOOPBACK: 'true',
    });
    assert.equal(c.host, '10.0.0.5');
    assert.ok(isLoopbackHost('::1') && isLoopbackHost('localhost') && !isLoopbackHost('0.0.0.0'));
  });

  test('config errors name the variable, never the value', () => {
    try {
      loadConfig({ CARELINK_BRIDGE_SECRET: 'tiny-secret-value' });
      assert.fail('expected throw');
    } catch (e) {
      assert.ok(!(e as Error).message.includes('tiny-secret-value'));
    }
  });

  test('out-of-range numbers are refused', () => {
    assert.throws(() => loadConfig({ CARELINK_BRIDGE_SECRET: TEST_SECRET, CARELINK_SGV_LIMIT: '0' }), /CARELINK_SGV_LIMIT/);
    assert.throws(() => loadConfig({ CARELINK_BRIDGE_SECRET: TEST_SECRET, CARELINK_BRIDGE_PORT: 'abc' }), /CARELINK_BRIDGE_PORT/);
  });
});

// ---------------------------------------------------------------------------
describe('shared-secret authentication', () => {
  test('constant-time comparison accepts only the exact secret', () => {
    assert.equal(secretMatches(TEST_SECRET, TEST_SECRET), true);
    assert.equal(secretMatches(TEST_SECRET + 'x', TEST_SECRET), false);
    assert.equal(secretMatches('', TEST_SECRET), false);
    assert.equal(secretMatches(undefined, TEST_SECRET), false);
    assert.equal(secretMatches([TEST_SECRET], TEST_SECRET), false);
  });

  for (const path of ['/carelink/authorize-url', '/carelink/exchange', '/carelink/sync', '/carelink/refresh']) {
    test(`${path}: missing secret -> 401`, async () => {
      const r = await call(bridge.url, path, { secret: null, body: {} });
      assert.equal(r.status, 401);
      assert.equal(r.json.error.code, 'BRIDGE_UNAUTHORIZED');
    });

    test(`${path}: incorrect secret -> 401`, async () => {
      const r = await call(bridge.url, path, { secret: TEST_SECRET.slice(0, -1) + 'Z', body: {} });
      assert.equal(r.status, 401);
    });
  }

  test('a Firebase-style bearer token is not accepted as bridge auth', async () => {
    const r = await call(bridge.url, '/carelink/sync', {
      secret: null, body: {}, headers: { authorization: 'Bearer eyJhbGciOiJSUzI1NiJ9.synthetic.firebase' },
    });
    assert.equal(r.status, 401);
  });

  test('authentication is checked before the body is parsed', async () => {
    const r = await call(bridge.url, '/carelink/sync', { secret: null, body: '{not json' });
    assert.equal(r.status, 401);
  });

  test('the 401 body does not echo the presented secret', async () => {
    const r = await call(bridge.url, '/carelink/sync', { secret: 'presented-wrong-secret-xyz-0123456789', body: {} });
    assert.ok(!r.text.includes('presented-wrong-secret'));
  });
});

// ---------------------------------------------------------------------------
describe('transport-level request handling', () => {
  test('malformed JSON -> 400 BRIDGE_MALFORMED_JSON', async () => {
    const r = await call(bridge.url, '/carelink/sync', { body: '{"username": ' });
    assert.equal(r.status, 400);
    assert.equal(r.json.error.code, 'BRIDGE_MALFORMED_JSON');
  });

  test('non-JSON content type -> 415', async () => {
    const r = await call(bridge.url, '/carelink/sync', { body: 'a=b', contentType: 'application/x-www-form-urlencoded' });
    assert.equal(r.status, 415);
  });

  test('declared oversize body -> 413 without reading it', async () => {
    const big = JSON.stringify({ username: 'x'.repeat(40 * 1024) });
    const r = await call(bridge.url, '/carelink/sync', { body: big });
    assert.equal(r.status, 413);
    assert.equal(r.json.error.code, 'BRIDGE_PAYLOAD_TOO_LARGE');
  });

  test('a body over the limit with a lying content-length is still refused', async () => {
    const small = await startBridge({ CARELINK_BRIDGE_MAX_BODY_BYTES: '1024' });
    try {
      // chunked: no content-length header at all
      const http = await import('node:http');
      const status = await new Promise<number>((resolve, reject) => {
        const req = http.request(small.url + '/carelink/sync', {
          method: 'POST',
          headers: { 'content-type': 'application/json', 'x-bridge-token': TEST_SECRET, 'transfer-encoding': 'chunked' },
        }, (res) => { res.resume(); resolve(res.statusCode ?? 0); });
        req.on('error', reject);
        req.write('{"username":"' + 'y'.repeat(4096) + '"}');
        req.end();
      });
      assert.equal(status, 413);
    } finally {
      await small.close();
    }
  });

  test('unknown route -> 404; wrong method -> 405', async () => {
    assert.equal((await call(bridge.url, '/carelink/unknown', { body: {} })).status, 404);
    assert.equal((await call(bridge.url, '/api/me/glucose', { method: 'GET' })).status, 404);
    const r = await call(bridge.url, '/carelink/sync', { method: 'GET' });
    assert.equal(r.status, 405);
    assert.equal(r.headers['allow'], 'POST');
  });

  test('/healthz is information-free', async () => {
    const r = await call(bridge.url, '/healthz', { method: 'GET', secret: null });
    assert.equal(r.status, 200);
    assert.deepEqual(r.json, { status: 'ok' });
  });

  test('responses are never cacheable', async () => {
    const r = await call(bridge.url, '/carelink/sync', { body: {} });
    assert.equal(r.headers['cache-control'], 'no-store');
    assert.equal(r.headers['x-content-type-options'], 'nosniff');
  });
});

// ---------------------------------------------------------------------------
describe('schema validation', () => {
  const syncBody = (over: Record<string, unknown> = {}) => ({ username: 'synthetic.user', session: makeSession(), ...over });

  async function expectInvalid(path: string, body: unknown, fieldHint: string): Promise<void> {
    const r = await call(bridge.url, path, { body: body as object });
    assert.equal(r.status, 400, `expected 400 for ${fieldHint}: ${r.text}`);
    assert.equal(r.json.error.code, 'BRIDGE_INVALID_REQUEST');
    assert.ok(
      (r.json.error.issues as string[]).some((i) => i.startsWith(fieldHint)),
      `issues should mention ${fieldHint}: ${JSON.stringify(r.json.error.issues)}`,
    );
  }

  test('authorize-url: challenge must be a 43-char base64url S256 value', async () => {
    await expectInvalid('/carelink/authorize-url', { state: VALID_STATE }, 'challenge');
    await expectInvalid('/carelink/authorize-url', { challenge: 'short', state: VALID_STATE }, 'challenge');
    await expectInvalid('/carelink/authorize-url', { challenge: VALID_CHALLENGE + '=', state: VALID_STATE }, 'challenge');
    await expectInvalid('/carelink/authorize-url', { challenge: VALID_CHALLENGE.replace('-', '+'), state: VALID_STATE }, 'challenge');
  });

  test('authorize-url: state required, URL-safe, >= 22 chars', async () => {
    await expectInvalid('/carelink/authorize-url', { challenge: VALID_CHALLENGE }, 'state');
    await expectInvalid('/carelink/authorize-url', { challenge: VALID_CHALLENGE, state: 'abc' }, 'state');
    await expectInvalid('/carelink/authorize-url', { challenge: VALID_CHALLENGE, state: VALID_STATE + '&x=1' }, 'state');
  });

  test('authorize-url: region must be EU or US', async () => {
    await expectInvalid('/carelink/authorize-url', { challenge: VALID_CHALLENGE, state: VALID_STATE, region: 'APAC' }, 'region');
  });

  test('exchange: verifier must be 43–128 RFC 7636 characters', async () => {
    await expectInvalid('/carelink/exchange', { code: 'abc' }, 'verifier');
    await expectInvalid('/carelink/exchange', { code: 'abc', verifier: 'x'.repeat(42) }, 'verifier');
    await expectInvalid('/carelink/exchange', { code: 'abc', verifier: 'x'.repeat(129) }, 'verifier');
    await expectInvalid('/carelink/exchange', { code: 'abc', verifier: 'x'.repeat(42) + ' ' }, 'verifier');
  });

  test('exchange: code required, no whitespace, bounded', async () => {
    await expectInvalid('/carelink/exchange', { verifier: VALID_VERIFIER }, 'code');
    await expectInvalid('/carelink/exchange', { code: '', verifier: VALID_VERIFIER }, 'code');
    await expectInvalid('/carelink/exchange', { code: 'has space', verifier: VALID_VERIFIER }, 'code');
    await expectInvalid('/carelink/exchange', { code: 'c'.repeat(2049), verifier: VALID_VERIFIER }, 'code');
    await expectInvalid('/carelink/exchange', { code: 123, verifier: VALID_VERIFIER }, 'code');
  });

  test('a password is refused outright on every endpoint', async () => {
    await expectInvalid('/carelink/sync', syncBody({ password: 'x' }), 'password');
    await expectInvalid('/carelink/exchange', { code: 'a', verifier: VALID_VERIFIER, password: 'x' }, 'password');
    await expectInvalid('/carelink/authorize-url', { challenge: VALID_CHALLENGE, state: VALID_STATE, careLinkPassword: 'x' }, 'careLinkPassword');
  });

  test('unknown fields are rejected (strict schemas)', async () => {
    await expectInvalid('/carelink/sync', syncBody({ userId: 'u1' }), 'userId');
    await expectInvalid('/carelink/refresh', { session: { ...makeSession(), extra: 1 } }, 'session.extra');
  });

  test('sync: username is required and sane', async () => {
    await expectInvalid('/carelink/sync', { session: makeSession() }, 'username');
    await expectInvalid('/carelink/sync', syncBody({ username: '' }), 'username');
    await expectInvalid('/carelink/sync', syncBody({ username: ' padded ' }), 'username');
    await expectInvalid('/carelink/sync', syncBody({ username: 'a\nb' }), 'username');
    await expectInvalid('/carelink/sync', syncBody({ username: 'u'.repeat(255) }), 'username');
  });

  test('sync/refresh: the complete session is required', async () => {
    for (const field of ['access_token', 'refresh_token', 'client_id', 'token_url']) {
      const s: Record<string, unknown> = { ...makeSession() };
      delete s[field];
      await expectInvalid('/carelink/sync', syncBody({ session: s }), `session.${field}`);
      await expectInvalid('/carelink/refresh', { session: s }, `session.${field}`);
    }
    await expectInvalid('/carelink/sync', syncBody({ session: 'token' }), 'session');
    await expectInvalid('/carelink/refresh', {}, 'session');
  });

  test('session.token_url must be https on an allow-listed CareLink host', async () => {
    const bad = [
      'http://carelink-login.minimed.eu/oauth/token',
      'https://evil.example.com/oauth/token',
      'https://carelink-login.minimed.eu.evil.com/oauth/token',
      'https://notminimed.eu/oauth/token',
      'https://user:pass@carelink-login.minimed.eu/oauth/token',
      'not a url',
    ];
    for (const token_url of bad) {
      await expectInvalid('/carelink/refresh', { session: { ...makeSession(), token_url } }, 'session.token_url');
    }
  });

  test('sync: bounds on sgvLimit, countryCode, lang', async () => {
    for (const sgvLimit of [0, 289, 1.5, '24']) {
      await expectInvalid('/carelink/sync', syncBody({ sgvLimit }), 'sgvLimit');
    }
    await expectInvalid('/carelink/sync', syncBody({ countryCode: 'SAU' }), 'countryCode');
    await expectInvalid('/carelink/sync', syncBody({ lang: 'english' }), 'lang');
  });

  test('validation issues name fields, never echo values', async () => {
    const secretish = 'SHOULD-NOT-ECHO-' + 'q'.repeat(30);
    const r = await call(bridge.url, '/carelink/exchange', { body: { code: secretish + ' ', verifier: secretish + '!' } });
    assert.equal(r.status, 400);
    assert.ok(!r.text.includes('SHOULD-NOT-ECHO'));
  });

  test('a top-level array is not a valid request', async () => {
    const r = await call(bridge.url, '/carelink/sync', { body: '[]' });
    assert.equal(r.status, 400);
  });

  test('an invalid request never reaches CareLink', async () => {
    net = installMockNetwork(() => undefined);
    await call(bridge.url, '/carelink/sync', { body: syncBody({ username: '' }) });
    await call(bridge.url, '/carelink/exchange', { body: { code: 'x' } });
    assert.equal(net.requests.length, 0);
  });
});

// ---------------------------------------------------------------------------
describe('safe errors', () => {
  test('upstream failure bodies, messages and stack traces are not exposed', async () => {
    const leak = 'UPSTREAM-LEAK-access_token=abc123';
    net = installMockNetwork((req) => {
      if (req.url === DISCOVERY_EU) return discoveryResponse();
      if (req.url === SSO_CONFIG_URL) return ssoConfigResponse();
      if (req.url === TOKEN_URL) return { status: 500, data: { error: leak, stack: 'at secret (file.ts:1)' } };
      return undefined;
    });
    const r = await call(bridge.url, '/carelink/exchange', { body: { code: 'synthetic-code', verifier: VALID_VERIFIER } });
    assert.equal(r.status, 502);
    assert.equal(r.json.error.code, 'CARELINK_TEMPORARY_ERROR');
    assert.ok(!r.text.includes('UPSTREAM-LEAK'));
    assert.ok(!/\bat\s+\S+\s+\(/.test(r.text), 'no stack frames');
    assert.deepEqual(Object.keys(r.json).sort(), ['error', 'session', 'sessionRefreshed']);
  });

  test('an unreachable CareLink is NETWORK_ERROR and retryable', async () => {
    net = installMockNetwork(() => ({ status: 0, networkError: 'ECONNREFUSED' }));
    const r = await call(bridge.url, '/carelink/authorize-url', { body: { challenge: VALID_CHALLENGE, state: VALID_STATE } });
    assert.equal(r.status, 502);
    assert.equal(r.json.error.code, 'CARELINK_NETWORK_ERROR');
    assert.equal(r.json.error.retryable, true);
    assert.equal(r.json.error.requiresReauth, false);
  });
});

// ---------------------------------------------------------------------------
describe('no sensitive logging', () => {
  test('tokens, codes, verifiers, challenges, state, URLs and usernames never reach any output', async () => {
    const username = 'synthetic-patient-username-7Q';
    const code = 'synthetic-authorization-code-55Z';
    const expired = makeSession({ marker: 'LOG', expired: true });
    const rotatedAccess = 'rotated-access-token-LOG-9f8e7d';
    const rotatedRefresh = 'rotated-refresh-token-LOG-1a2b3c';
    const serverNow = Date.UTC(2026, 10, 21, 10, 0, 0);

    net = installMockNetwork(combine(
      (req) => {
        if (req.url === DISCOVERY_EU) return discoveryResponse();
        if (req.url === SSO_CONFIG_URL) return ssoConfigResponse();
        if (req.url === TOKEN_URL && req.body.includes('grant_type=authorization_code')) {
          return { status: 200, data: { access_token: 'exchanged-access-LOG-x1', refresh_token: 'exchanged-refresh-LOG-x2' } };
        }
        if (req.url === TOKEN_URL && req.body.includes('grant_type=refresh_token')) {
          return { status: 200, data: { access_token: rotatedAccess, refresh_token: rotatedRefresh } };
        }
        return undefined;
      },
      careLinkPatientRoutes(() => ({ status: 200, data: careLinkData({ serverNow, sgs: [{ minutesAgo: 5, sg: 111 }] }) })),
    ));

    const { output } = await captureOutput(async () => {
      const a = await call(bridge.url, '/carelink/authorize-url', { body: { challenge: VALID_CHALLENGE, state: VALID_STATE } });
      assert.equal(a.status, 200);
      const e = await call(bridge.url, '/carelink/exchange', { body: { code, verifier: VALID_VERIFIER } });
      assert.equal(e.status, 200);
      const s = await call(bridge.url, '/carelink/sync', { body: { username, session: expired } });
      assert.equal(s.status, 200, s.text);
      const f = await call(bridge.url, '/carelink/exchange', { body: { code, verifier: 'x'.repeat(42) } });
      assert.equal(f.status, 400);
    });

    const everything = output + '\n' + bridge.logs.join('\n');
    const forbidden = [
      username, code, VALID_VERIFIER, VALID_CHALLENGE, VALID_STATE,
      expired.access_token, expired.refresh_token, rotatedAccess, rotatedRefresh,
      'exchanged-access-LOG-x1', 'exchanged-refresh-LOG-x2', '/authorize?', 'Bearer ',
    ];
    for (const value of forbidden) {
      assert.ok(!everything.includes(value), `log output must not contain ${value.slice(0, 12)}…`);
    }
    // ...but the request log does exist and is structured.
    const lines = bridge.logs.map((l) => JSON.parse(l));
    assert.ok(lines.some((l) => l.event === 'request' && l.route === 'sync' && l.status === 200));
    for (const l of lines) {
      assert.deepEqual(
        Object.keys(l).filter((k) => !['ts', 'level', 'event', 'route', 'method', 'status', 'durationMs', 'errorCode'].includes(k)),
        [],
      );
    }
  });
});
