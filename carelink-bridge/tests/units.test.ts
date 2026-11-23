/**
 * Unit tests for pure pieces, plus static checks of the module boundary
 * (no Firebase/Firestore/disk/database, upstream license present).
 */
import { test, describe } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { parseRedirect, CARELINK_REDIRECT_SCHEME } from '../src/carelink/oauth.js';
import { RequestScopedTokenPersistence } from '../src/carelink/request-scoped-persistence.js';
import { MedtronicError, MedtronicErrorCode, classifyError, isRetryable, requiresReauth } from '../src/carelink/errors.js';
import { mapEntries, mapEntry, MEDTRONIC_SOURCE } from '../src/carelink/mapper.js';
import { isAllowedTokenUrl } from '../src/api/schemas.js';
import { makeSession } from './helpers.js';

const here = path.dirname(fileURLToPath(import.meta.url));
// dist-test/tests -> project root
const ROOT = path.resolve(here, '..', '..');
const SRC = path.join(ROOT, 'src');

function walk(dir: string): string[] {
  return fs.readdirSync(dir, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? walk(path.join(dir, e.name)) : [path.join(dir, e.name)]);
}

// ---------------------------------------------------------------------------
describe('redirect parsing (kept for the Milestone 7 emulator adapter)', () => {
  test('extracts code and state from the custom-scheme redirect', () => {
    assert.deepEqual(
      parseRedirect(`${CARELINK_REDIRECT_SCHEME}:/sso?code=syn-code&state=syn-state`),
      { code: 'syn-code', state: 'syn-state' },
    );
  });
  test('ignores other schemes, missing codes and garbage', () => {
    assert.equal(parseRedirect('https://evil.example/sso?code=x&state=y'), null);
    assert.equal(parseRedirect(`${CARELINK_REDIRECT_SCHEME}:/sso?state=only`), null);
    assert.equal(parseRedirect(''), null);
  });
});

// ---------------------------------------------------------------------------
describe('request-scoped token persistence', () => {
  test('starts unrefreshed and hands out copies', async () => {
    const s = makeSession();
    const original = s.access_token;
    const p = new RequestScopedTokenPersistence(s);
    const loaded = (await p.load())!;
    loaded.access_token = 'mutated';
    assert.equal((await p.load())!.access_token, original);
    assert.equal(p.refreshed, false);
    await p.save({ ...s, access_token: 'new' });
    assert.equal(s.access_token, original, "the caller's object is never mutated");
  });
  test('save marks refreshed; discard wins over save', async () => {
    const p = new RequestScopedTokenPersistence(makeSession());
    await p.save({ ...makeSession(), access_token: 'new' });
    assert.equal(p.refreshed, true);
    assert.equal(p.current()!.access_token, 'new');
    await p.discard();
    assert.equal(p.refreshed, false);
    assert.equal(p.discarded, true);
    assert.equal(p.current(), null);
  });
  test('two instances never share state', async () => {
    const a = new RequestScopedTokenPersistence(makeSession({ marker: 'A' }));
    const b = new RequestScopedTokenPersistence(makeSession({ marker: 'B' }));
    await a.save({ ...makeSession({ marker: 'A' }), access_token: 'a-new' });
    assert.equal(b.refreshed, false);
    assert.notEqual(b.current()!.access_token, 'a-new');
  });
});

// ---------------------------------------------------------------------------
describe('error classification (conservative about reauth)', () => {
  const cases: Array<[unknown, string]> = [
    [{ response: { status: 401 } }, MedtronicErrorCode.REAUTH_REQUIRED],
    [{ response: { status: 403 } }, MedtronicErrorCode.REAUTH_REQUIRED],
    [new Error('Refresh token rejected. Re-authentication required.'), MedtronicErrorCode.REAUTH_REQUIRED],
    [{ response: { status: 429 } }, MedtronicErrorCode.RATE_LIMITED],
    [{ response: { status: 503 } }, MedtronicErrorCode.TEMPORARY_ERROR],
    [{ response: { status: 400 } }, MedtronicErrorCode.BAD_RESPONSE],
    [{ code: 'ECONNREFUSED', message: 'connect ECONNREFUSED' }, MedtronicErrorCode.NETWORK_ERROR],
    [{ code: 'ECONNABORTED', message: 'timeout of 15000ms exceeded' }, MedtronicErrorCode.NETWORK_ERROR],
    [new Error('All carepartner data endpoints failed'), MedtronicErrorCode.BAD_RESPONSE],
    [new Error('No BLE endpoint found in country settings'), MedtronicErrorCode.BAD_RESPONSE],
    [new MedtronicError(MedtronicErrorCode.AUTH_CODE_REJECTED), MedtronicErrorCode.AUTH_CODE_REJECTED],
    [new Error('something odd'), MedtronicErrorCode.TEMPORARY_ERROR],
  ];
  for (const [err, code] of cases) {
    test(`${JSON.stringify(err) === '{}' ? (err as Error).message : JSON.stringify(err)} -> ${code}`, () => {
      assert.equal(classifyError(err).code, code);
    });
  }
  test('a 400 (e.g. missing username) is NOT treated as reauth', () => {
    assert.equal(requiresReauth(classifyError({ response: { status: 400 } }).code), false);
  });
  test('safe messages never contain upstream text', () => {
    const c = classifyError(new Error('secret-token-abc leaked'));
    assert.ok(!c.message.includes('secret-token-abc'));
  });
  test('flags', () => {
    assert.equal(isRetryable(MedtronicErrorCode.NETWORK_ERROR), true);
    assert.equal(isRetryable(MedtronicErrorCode.REAUTH_REQUIRED), false);
    assert.equal(isRetryable(MedtronicErrorCode.AUTH_CODE_REJECTED), false);
  });
});

// ---------------------------------------------------------------------------
describe('mapper (unchanged from the standalone)', () => {
  const base = { type: 'sgv' as const, dateString: '', device: 'connect-ngp' };
  test('maps one entry', () => {
    const t = Date.UTC(2026, 10, 21, 9, 55);
    assert.deepEqual(mapEntry({ ...base, sgv: 120.4, date: t, direction: 'Flat' }), {
      source: MEDTRONIC_SOURCE, sgv: 120, direction: 'Flat', recordedAt: '2026-11-21T09:55:00.000Z', sourceRecordId: `sg-${t}`,
    });
  });
  test('"NONE"/"NOT_COMPUTABLE"/blank directions become null', () => {
    for (const d of ['NONE', 'NOT COMPUTABLE', 'NOT_COMPUTABLE', '  ']) {
      assert.equal(mapEntry({ ...base, sgv: 100, date: 1, direction: d })!.direction, null);
    }
  });
  test('drops unusable entries; sorts newest first', () => {
    const out = mapEntries([
      { ...base, sgv: 1, date: 1000 },
      { ...base, sgv: Number.NaN, date: 2000 },
      { ...base, sgv: 3, date: 3000 },
      { ...base, sgv: 4, date: Number.NaN },
    ]);
    assert.deepEqual(out.map((r) => r.sgv), [3, 1]);
  });
});

// ---------------------------------------------------------------------------
describe('token_url allow-list', () => {
  const suffixes = ['minimed.eu', 'minimed.com'];
  test('accepts CareLink hosts', () => {
    assert.ok(isAllowedTokenUrl('https://carelink-login.minimed.eu/oauth/token', suffixes));
    assert.ok(isAllowedTokenUrl('https://carelink-login.minimed.com/oauth/token', suffixes));
  });
  test('rejects look-alikes', () => {
    assert.ok(!isAllowedTokenUrl('https://minimed.eu.attacker.io/oauth/token', suffixes));
    assert.ok(!isAllowedTokenUrl('https://attackerminimed.eu/oauth/token', suffixes));
    assert.ok(!isAllowedTokenUrl('http://carelink-login.minimed.eu/oauth/token', suffixes));
  });
});

// ---------------------------------------------------------------------------
describe('module boundary (static)', () => {
  const files = walk(SRC).filter((f) => f.endsWith('.ts'));
  const sources = files.map((f) => ({ f: path.relative(ROOT, f), text: fs.readFileSync(f, 'utf8') }));

  test('no Firebase, Firestore, SQLite or database dependency anywhere', () => {
    for (const { f, text } of sources) {
      assert.ok(!/from ['"](firebase|firebase-admin|@google-cloud\/firestore|node:sqlite|sqlite3?|better-sqlite3)/.test(text), f);
    }
    const pkg = JSON.parse(fs.readFileSync(path.join(ROOT, 'package.json'), 'utf8'));
    assert.deepEqual(Object.keys(pkg.dependencies).sort(), ['axios', 'qs']);
  });

  test('no filesystem access anywhere in the runtime code', () => {
    for (const { f, text } of sources) {
      assert.ok(!/from ['"](node:)?fs(\/promises)?['"]/.test(text), `${f} must not import fs`);
    }
  });

  test('no puppeteer / child_process in Milestone 1 (emulator onboarding is Milestone 7)', () => {
    for (const { f, text } of sources) {
      assert.ok(!/puppeteer|child_process/.test(text.replace(/\/\/.*$|\/\*[\s\S]*?\*\//gm, '')), f);
    }
  });

  test('the vendored tree carries the upstream MIT license and notice', () => {
    const license = fs.readFileSync(path.join(SRC, 'vendor', 'LICENSE'), 'utf8');
    assert.match(license, /MIT License/);
    assert.match(license, /Copyright \(c\) 2025 Domien/);
    const notice = fs.readFileSync(path.join(SRC, 'vendor', 'NOTICE.md'), 'utf8');
    assert.match(notice, /ca5e3819cbf288410fd556a2270076b5d9407483/);
    const index = fs.readFileSync(path.join(SRC, 'vendor', 'index.ts'), 'utf8');
    assert.match(index, /NovaLux12\/carelink-bridge/);
  });

  test('the vendored verbose logger is never switched on', () => {
    for (const { f, text } of sources) {
      assert.ok(!/setVerbose\(\s*true/.test(text), f);
    }
  });
});
