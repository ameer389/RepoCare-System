/**
 * Maps the vendored CareLink parser output into RepoCare's internal format.
 *
 * This is the boundary: above it nothing knows about CareLink, below it
 * nothing knows about RepoCare's database.
 */
import type { NightscoutSGVEntry } from '../vendor/types/nightscout.js';
import type { RepoCareReading } from './types.js';

export const MEDTRONIC_SOURCE = 'medtronic_carelink';

/**
 * CareLink exposes no stable per-reading id. The sensor emits on a fixed
 * 5-minute cadence, so the recording timestamp identifies a reading uniquely
 * within one patient's stream -- which is exactly the scope we need, since
 * every row is already keyed by user_id.
 */
function deriveSourceRecordId(recordedAtMs: number): string {
  return `sg-${recordedAtMs}`;
}

/**
 * CareLink reports a trend only for the most recent reading. Anything falsy,
 * or the explicit "no value" markers, becomes null -- never an inferred
 * direction, because a wrong trend arrow is worse than no arrow.
 */
function normalizeDirection(direction: string | undefined): string | null {
  if (!direction) return null;
  const d = direction.trim();
  if (!d || d === 'NONE' || d === 'NOT COMPUTABLE' || d === 'NOT_COMPUTABLE') return null;
  return d;
}

export function mapEntry(entry: NightscoutSGVEntry): RepoCareReading | null {
  if (typeof entry.sgv !== 'number' || !Number.isFinite(entry.sgv)) return null;
  if (typeof entry.date !== 'number' || !Number.isFinite(entry.date)) return null;

  return {
    source: MEDTRONIC_SOURCE,
    sgv: Math.round(entry.sgv),
    direction: normalizeDirection(entry.direction),
    recordedAt: new Date(entry.date).toISOString(),
    sourceRecordId: deriveSourceRecordId(entry.date),
  };
}

/** Map a batch, dropping unusable entries, newest first. */
export function mapEntries(entries: NightscoutSGVEntry[]): RepoCareReading[] {
  const mapped: RepoCareReading[] = [];
  for (const e of entries) {
    const r = mapEntry(e);
    if (r) mapped.push(r);
  }
  mapped.sort((a, b) => Date.parse(b.recordedAt) - Date.parse(a.recordedAt));
  return mapped;
}
