/**
 * CareLink Bridge entry point.
 *
 * Reads configuration from the environment (see README / .env.example),
 * refuses to start on an unsafe configuration, and binds to loopback by
 * default. The bridge persists nothing: no database, no files, no Firebase.
 */
import { createBridgeServer } from './api/app.js';
import { BridgeLogger } from './api/logger.js';
import { ConfigError, loadConfig } from './config/env.js';

function main(): void {
  let config;
  try {
    config = loadConfig();
  } catch (err) {
    // ConfigError messages name variables, never values.
    const msg = err instanceof ConfigError ? err.message : 'Invalid configuration';
    process.stderr.write(`carelink-bridge: ${msg}\n`);
    process.exit(1);
  }

  const logger = new BridgeLogger();
  const server = createBridgeServer(config, { logger });

  server.listen(config.port, config.host, () => {
    logger.lifecycle('listening', { host: config.host, port: config.port });
  });

  const shutdown = (): void => {
    server.close(() => {
      logger.lifecycle('stopped');
      process.exit(0);
    });
    setTimeout(() => process.exit(0), 5_000).unref();
  };
  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}

main();
