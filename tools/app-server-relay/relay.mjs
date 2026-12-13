// A single-user, single-phone relay. Neither phone setup secrets nor client API
// keys are persisted. TLS terminates here: use only a relay you trust.
import { randomBytes, timingSafeEqual } from 'node:crypto';
import { WebSocketServer, WebSocket } from 'ws';

const MAX_REQUEST = 64 * 1024;
const SESSION_MS = 30 * 60_000;

function fail(res, status, message) {
  if (res.headersSent) return res.destroy();
  res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify({ error: { message, type: 'relay_error', code: status } }));
}

function routeAllowed(method, path) {
  return method === 'GET' && /^\/v1\/models(?:\/[a-zA-Z0-9_~-][a-zA-Z0-9_.~-]{0,255})?$/.test(path)
    || method === 'POST' && path === '/v1/chat/completions';
}

function validPhoneHeader(value, token) {
  const actual = Buffer.from(value ?? '');
  const expected = Buffer.from('Bearer ' + token);
  return actual.length === expected.length && timingSafeEqual(actual, expected);
}

export function attachRelay(server, token, { ttlMs = SESSION_MS } = {}) {
  if (typeof token !== 'string' || !/^[a-zA-Z0-9_-]{32,128}$/.test(token)) {
    throw new Error('Set TM_SETUP_TOKEN to 32–128 random base64url characters.');
  }
  const sockets = new WebSocketServer({
    noServer: true, maxPayload: 32 * 1024, perMessageDeflate: false, clientTracking: false
  });
  let current;
  server.maxConnections = 40;
  server.requestTimeout = 20_000;
  server.headersTimeout = 10_000;
  server.on('upgrade', (req, socket, head) => {
    const reject = status => socket.end('HTTP/1.1 ' + status + '\r\nConnection: close\r\nContent-Length: 0\r\n\r\n');
    if (req.url !== '/_tinymodels/share' || req.headers.origin != null ||
        !validPhoneHeader(req.headers.authorization, token)) return reject('401 Unauthorized');
    if (current) return reject('409 Conflict');
    sockets.handleUpgrade(req, socket, head, phone => {
      const session = randomBytes(24).toString('base64url');
      const state = current = { phone, session, calls: 0, reset: Date.now() + 60_000 };
      const drop = () => {
        if (current !== state) return;
        current = undefined;
        clearTimeout(expiry);
        clearInterval(pulse);
        if (state.pending) fail(state.pending.res, 503, 'Session closed');
        phone.terminate();
      };
      const expiry = setTimeout(drop, Math.min(SESSION_MS, ttlMs)).unref();
      let alive = true;
      const pulse = setInterval(() => {
        if (!alive) return drop();
        alive = false;
        phone.ping();
      }, 20_000).unref();
      phone.on('pong', () => { alive = true; });
      phone.on('error', drop);
      phone.on('close', drop);
      phone.on('message', (bytes, binary) => {
        if (binary) return drop();
        try {
          const f = JSON.parse(bytes.toString());
          const active = state.pending;
          if (!active || f.id !== active.id) return; // Late frame after client cancellation
          const { res } = active;
          if (f.type === 'response' && !res.headersSent && Number.isInteger(f.status)
              && f.status >= 200 && f.status <= 599) {
            res.writeHead(f.status, {
              'Content-Type': f.sse ? 'text/event-stream; charset=utf-8' : 'application/json; charset=utf-8',
              'X-TinyModels-Session': session, 'Cache-Control': 'no-store, no-transform',
              'X-Content-Type-Options': 'nosniff', 'X-Accel-Buffering': 'no'
            });
            res.flushHeaders();
          } else if (f.type === 'data' && res.headersSent && typeof f.body === 'string') {
            res.write(Buffer.from(f.body, 'base64'));
            if (res.writableLength > 256 * 1024) res.destroy();
          } else if (f.type === 'end' && res.headersSent) {
            state.pending = undefined;
            res.end();
          } else {
            fail(res, 502, 'Phone request failed');
          }
        } catch {
          drop();
        }
      });
      phone.send(JSON.stringify({ type: 'ready', session }));
    });
  });

  server.on('request', (req, res) => {
    const state = current;
    if (!state || !req.url.startsWith('/' + state.session + '/')) return fail(res, 404, 'No active session');
    const path = req.url.slice(state.session.length + 1);
    if (!routeAllowed(req.method, path)) return fail(res, 404, 'Unsupported endpoint');
    if (req.headers.origin != null) return fail(res, 403, 'Browser access disabled');
    if (state.pending) return fail(res, 429, 'Phone busy');
    if (Date.now() >= state.reset) { state.calls = 0; state.reset = Date.now() + 60_000; }
    if (++state.calls > 60) return fail(res, 429, 'Request limit reached');
    if (Number(req.headers['content-length'] ?? 0) > MAX_REQUEST) return fail(res, 413, 'Request too large');
    if (req.method === 'POST' && !/^application\/json(?:\s*;|$)/i.test(req.headers['content-type'] ?? '')) {
      return fail(res, 415, 'Expected application/json');
    }
    const authorization = req.headers.authorization ?? '';
    if (authorization && !/^Bearer [a-zA-Z0-9_.~-]{1,256}$/.test(authorization)) return fail(res, 401, 'Invalid credentials');
    const id = randomBytes(12).toString('hex');
    const active = state.pending = { id, res };
    let forwarded = false, total = 0;
    const chunks = [];
    const timeout = setTimeout(() => fail(res, 504, 'Request timed out'), 5 * 60_000).unref();
    res.on('close', () => {
      clearTimeout(timeout);
      if (state.pending !== active) return;
      state.pending = undefined;
      if (forwarded && state.phone.readyState === WebSocket.OPEN) {
        state.phone.send(JSON.stringify({ type: 'cancel', id }));
      }
    });
    req.on('error', () => res.destroy());
    req.on('data', data => {
      if ((total += data.length) > MAX_REQUEST || req.method === 'GET') {
        if (!res.writableEnded) fail(res, 413, 'Request too large');
        return;
      }
      chunks.push(data);
    });
    req.on('end', () => {
      if (res.destroyed || res.writableEnded || current !== state || state.pending !== active) return;
      forwarded = true;
      state.phone.send(JSON.stringify({
        type: 'request', id, method: req.method, path, authorization,
        body: Buffer.concat(chunks).toString('base64')
      }));
    });
  });
}
