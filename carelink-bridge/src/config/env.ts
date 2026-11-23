/**
 * Bridge configuration, read once from the environment.
 *
 * Fails closed: a missing/short secret, an unparsable number, or a
 * non-loopback bind without explicit opt-in stops the process at startup
 * instead of running with a weaker posture. Error messages name the variable,
 * never its value.
 */
import type { CareLinkContext, CareLinkRegion } from '../carelink/types.js';

export const MIN_SECRET_LENGTH = 32;

export interface BridgeConfig {
  host: string;
  port: number;
  /** Shared secret Spring sends in X-Bridge-Token. Never logged. */
  secret: string;
  maxBodyBytes: number;
  /** Outer ceiling for one upstream operation (sync/refresh/exchange). */
  upstreamDeadlineMs: number;
  defaults: CareLinkContext & { sgvLimit: number };
  /** Hostname suffixes a caller-supplied session.token_url may point at. */
  tokenHostSuffixes: string[];
}

export class ConfigError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'ConfigError';
  }
}

const LOOPBACK_HOSTS = new Set(['127.0.0.1', '::1', 'localhost']);

export function isLoopbackHost(host: string): boolean {
  return LOOPBACK_HOSTS.has(host.trim().toLowerCase());
}

type Env = Record<string, string | undefined>;

function intVar(env: Env, name: string, fallback: number, min: number, max: number): number {
  const raw = env[name];
  if (raw === undefined || raw.trim() === '') return fallback;
  if (!/^\d+$/.test(raw.trim())) throw new ConfigError(`${name} must be an integer`);
  const n = Number(raw.trim());
  if (n < min || n > max) throw new ConfigError(`${name} must be between ${min} and ${max}`);
  return n;
}

export function loadConfig(env: Env = process.env): BridgeConfig {
  const secret = env['CARELINK_BRIDGE_SECRET'] ?? '';
  if (secret.trim().length === 0) {
    throw new ConfigError('CARELINK_BRIDGE_SECRET is required');
  }
  if (secret.length < MIN_SECRET_LENGTH) {
    throw new ConfigError(`CARELINK_BRIDGE_SECRET must be at least ${MIN_SECRET_LENGTH} characters`);
  }

  const host = (env['CARELINK_BRIDGE_HOST'] ?? '127.0.0.1').trim();
  const allowNonLoopback = env['CARELINK_BRIDGE_ALLOW_NON_LOOPBACK'] === 'true';
  if (!isLoopbackHost(host) && !allowNonLoopback) {
    throw new ConfigError(
      'CARELINK_BRIDGE_HOST is not a loopback address; set CARELINK_BRIDGE_ALLOW_NON_LOOPBACK=true ' +
        'only behind a protected private network (see README)',
    );
  }

  const regionRaw = (env['CARELINK_REGION'] ?? 'EU').trim().toUpperCase();
  if (regionRaw !== 'EU' && regionRaw !== 'US') throw new ConfigError('CARELINK_REGION must be EU or US');

  const countryCode = (env['CARELINK_COUNTRY_CODE'] ?? 'sa').trim().toLowerCase();
  if (!/^[a-z]{2}$/.test(countryCode)) throw new ConfigError('CARELINK_COUNTRY_CODE must be a 2-letter code');

  const lang = (env['CARELINK_LANG'] ?? 'en').trim().toLowerCase();
  if (!/^[a-z]{2}$/.test(lang)) throw new ConfigError('CARELINK_LANG must be a 2-letter code');

  const suffixes = (env['CARELINK_TOKEN_HOST_SUFFIXES'] ?? 'minimed.eu,minimed.com')
    .split(',')
    .map((s) => s.trim().toLowerCase().replace(/^\.+/, ''))
    .filter((s) => s.length > 0);
  if (suffixes.length === 0 || suffixes.some((s) => !/^[a-z0-9.-]+\.[a-z]{2,}$/.test(s))) {
    throw new ConfigError('CARELINK_TOKEN_HOST_SUFFIXES must be a comma-separated list of domains');
  }

  return {
    host,
    port: intVar(env, 'CARELINK_BRIDGE_PORT', 4100, 1, 65535),
    secret,
    maxBodyBytes: intVar(env, 'CARELINK_BRIDGE_MAX_BODY_BYTES', 32 * 1024, 1024, 1024 * 1024),
    upstreamDeadlineMs: intVar(env, 'CARELINK_BRIDGE_UPSTREAM_DEADLINE_MS', 90_000, 1_000, 300_000),
    defaults: {
      region: regionRaw as CareLinkRegion,
      countryCode,
      lang,
      sgvLimit: intVar(env, 'CARELINK_SGV_LIMIT', 288, 1, 288),
    },
    tokenHostSuffixes: suffixes,
  };
}
