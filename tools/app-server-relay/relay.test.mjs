import { test } from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { createServer } from 'node:http';
import { WebSocket } from 'ws';
import { randomBytes } from 'node:crypto';
import { attachRelay } from './relay.mjs';

const token = randomBytes(32).toString('base64url');

async function bootstrap(t, options) {
  const http = createServer();
  attachRelay(http, token, options);
  http.listen(0, '127.0.0.1');
  await once(http, 'listening');
  const host = '127.0.0.1:' + http.address().port;
  const open = (key, origin) => new WebSocket('ws://' + host + '/_tinymodels/share', {
    headers: { Authorization: 'Bearer ' + key }, origin
  });
  t.after(() => { http.closeAllConnections(); http.close(); });
  const phone = open(token);
  t.after(() => phone.terminate());
  const { type, session } = JSON.parse((await once(phone, 'message'))[0]);
  assert.equal(type, 'ready');
  assert.match(session, /^[A-Za-z0-9_-]{32}$/);
  const request = (path = '/v1/models', options) => fetch('http://' + host + '/' + session + path, options);
  return { open, phone, request, session };
}

test('rejects untrusted phone registrations, browser requests, wrong routes and large payloads', async t => {
  const { request, open } = await bootstrap(t);
  for (const args of [['wrong'], [token, 'https://other.example']]) {
    const ws = open(...args);
    const [, error] = await once(ws, 'unexpected-response');
    assert.equal(error.statusCode, 401);
    error.destroy();
  }
  assert.equal((await request('/v1/other')).status, 404);
  assert.equal((await request('/v1/models?q=x')).status, 404);
  assert.equal((await request('/v1/models', { headers: { Origin: 'https://other.example' } })).status, 403);
  assert.equal((await request('/v1/chat/completions', {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: 'x'.repeat(66560)
  })).status, 413);
});

test('forwards only the allowed route, payload and bearer, and streams before completion', async t => {
  const { phone, request, session } = await bootstrap(t);
  const incoming = once(phone, 'message');
  const response = request('/v1/chat/completions', {
    method: 'POST', body: '{"stream":true}', headers: {
      'Content-Type': 'application/json', Authorization: 'Bearer client-key', Cookie: 'ignored=1'
    }
  });
  const frame = JSON.parse((await incoming)[0]);
  assert.equal(frame.path, '/v1/chat/completions');
  assert.equal(frame.method, 'POST');
  assert.equal(frame.authorization, 'Bearer client-key');
  assert.equal(Buffer.from(frame.body, 'base64').toString(), '{"stream":true}');
  assert(!JSON.stringify(frame).includes('ignored'));
  const send = (type, data = {}) => phone.send(JSON.stringify({ type, id: frame.id, ...data }));
  send('response', { status: 200, sse: true });
  send('data', { body: Buffer.from('data: first\n\n').toString('base64') });
  const res = await response;
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('x-tinymodels-session'), session);
  assert.match(res.headers.get('content-type'), /text\/event-stream/);
  const reader = res.body.getReader();
  assert.equal(Buffer.from((await reader.read()).value).toString(), 'data: first\n\n');
  assert.equal((await request()).status, 429);
  send('data', { body: Buffer.from('data: [DONE]\n\n').toString('base64') });
  send('end');
  assert.equal(Buffer.from((await reader.read()).value).toString(), 'data: [DONE]\n\n');
  assert.equal((await reader.read()).done, true);
  const disconnected = once(phone, 'close');
  phone.close();
  await disconnected;
  assert.equal((await request()).status, 404);
});

test('client cancellation reaches phone and session expires independently', async t => {
  const { phone, request } = await bootstrap(t, { ttlMs: 500 });
  const abort = new AbortController();
  const incoming = once(phone, 'message');
  const req = request('/v1/models', { signal: abort.signal }).catch(e => e.name);
  const { id } = JSON.parse((await incoming)[0]);
  const cancelled = once(phone, 'message');
  abort.abort();
  assert.equal(await req, 'AbortError');
  assert.deepEqual(JSON.parse((await cancelled)[0]), { type: 'cancel', id });
  await once(phone, 'close');
  assert.equal((await request()).status, 404);
});
