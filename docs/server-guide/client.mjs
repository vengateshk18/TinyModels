// Node.js 20+. Run: node client.mjs list|model|chat|stream
import { Readable } from 'node:stream';
import { createInterface } from 'node:readline';

async function events(body) {
  const lines = createInterface({ input: Readable.fromWeb(body), crlfDelay: Infinity });
  let parts = [];
  try {
    for await (const line of lines) {
      if (line.startsWith('data:')) parts.push(line.slice(5).replace(/^ /, ''));
      if (line !== '' || !parts.length) continue;
      const payload = parts.join('\n');
      parts = [];
      if (payload === '[DONE]') return;
      const item = JSON.parse(payload);
      if (item.error) throw Error(item.error.message);
      process.stdout.write(item.choices[0].delta.content ?? '');
    }
    throw Error('Stream closed before [DONE]');
  } finally { lines.close(); }
}

async function main(action) {
  const base = process.env.TINYMODELS_BASE_URL?.replace(/\/$/, '');
  const key = process.env.TINYMODELS_API_KEY, model = process.env.TINYMODELS_MODEL;
  if (!base || !key || (action !== 'list' && !model)) throw Error('Set the required environment variables.');
  const opts = { headers: { Authorization: 'Bearer ' + key }, redirect: 'manual',
                 signal: AbortSignal.timeout(300_000) };
  let path;
  if (action === 'list') path = '/models';
  else if (action === 'model') path = '/models/' + encodeURIComponent(model);
  else if (action === 'chat' || action === 'stream') {
    path = '/chat/completions'; opts.method = 'POST';
    opts.headers['Content-Type'] = 'application/json';
    opts.body = JSON.stringify({model, stream: action === 'stream', messages: [
      {role:'user',content:'Name a planet.'}, {role:'assistant',content:'Mars.'},
      {role:'user',content:'Give one fact about it.'}]});
  } else throw Error('Use list, model, chat or stream');
  const res = await fetch(base + path, opts);
  if (!res.ok) { await res.body?.cancel(); throw Error('HTTP ' + res.status); }
  if (action === 'stream') { await events(res.body); console.log(); }
  else if (action === 'list') for (const m of (await res.json()).data) console.log(m.id);
  else if (action === 'model') console.log(await res.json());
  else console.log((await res.json()).choices[0].message.content);
}
main(process.argv[2] ?? 'list').catch(e => { console.error(e.message); process.exitCode = 1; });
