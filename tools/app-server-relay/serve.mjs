// Run on a personal host with a trusted TLS certificate, behind a firewall.
// npm ci --ignore-scripts
// Export TM_SETUP_TOKEN (e.g. openssl rand -hex 32), TM_TLS_CERT and TM_TLS_KEY.
// Set TM_HOST to the interface to serve, and TM_PORT if not 8443. Then npm start.
// On the phone enter https://your-host:8443/#<TM_SETUP_TOKEN>. Never share that
// setup link; give clients only the temporary URL and the separate app API key.
import { createServer } from 'node:https';
import { readFileSync } from 'node:fs';
import { attachRelay } from './relay.mjs';

const env = process.env;
if (!env.TM_TLS_CERT || !env.TM_TLS_KEY) throw new Error('Set TM_TLS_CERT and TM_TLS_KEY to TLS certificate and key paths.');
const server = createServer({
  cert: readFileSync(env.TM_TLS_CERT),
  key: readFileSync(env.TM_TLS_KEY),
  minVersion: 'TLSv1.2'
});
attachRelay(server, env.TM_SETUP_TOKEN);
server.listen(Number(env.TM_PORT ?? 8443), env.TM_HOST ?? '127.0.0.1');
