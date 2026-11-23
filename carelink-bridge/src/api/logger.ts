/**
 * Request logger.
 *
 * Logs a fixed, allow-listed set of fields only: route NAME (never the raw
 * URL), method, status, duration and a classified error code. It has no
 * parameter through which a body, header, token, code, verifier, URL or
 * username could be passed, so sensitive values cannot reach the log by
 * accident.
 */
export interface RequestLogRecord {
  route: string;
  method: string;
  status: number;
  durationMs: number;
  errorCode?: string;
}

export type LogSink = (line: string) => void;

export const stdoutSink: LogSink = (line) => {
  process.stdout.write(line + '\n');
};

export class BridgeLogger {
  constructor(private readonly sink: LogSink = stdoutSink) {}

  request(rec: RequestLogRecord): void {
    this.emit('info', 'request', {
      route: rec.route,
      method: rec.method,
      status: rec.status,
      durationMs: rec.durationMs,
      ...(rec.errorCode ? { errorCode: rec.errorCode } : {}),
    });
  }

  lifecycle(event: 'listening' | 'stopped', fields: { host?: string; port?: number } = {}): void {
    this.emit('info', event, fields);
  }

  /** For unexpected faults: logs the error NAME only, never its message. */
  fault(route: string, err: unknown): void {
    const name = err instanceof Error ? err.name : typeof err;
    this.emit('error', 'unhandled_fault', { route, errorName: name });
  }

  private emit(level: string, event: string, fields: Record<string, unknown>): void {
    this.sink(JSON.stringify({ ts: new Date().toISOString(), level, event, ...fields }));
  }
}
