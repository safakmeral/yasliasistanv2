import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHandler } from '../src/handler.js';
import { DEFAULT_CONFIG, LISTEN } from '../src/config.js';
import { ACCESS_CODE, ENV } from './helpers.js';

const socket = { fake: 'socket' };
function setup(answer = () => ({ status: 101, webSocket: socket })) {
  const calls = [];
  const handle = createHandler({
    fetchImpl: async (url, init) => { calls.push({ url, init }); return answer(); },
    switchTo: (webSocket, headers) => ({ status: 101, webSocket, headers }),
  });
  return { handle, calls };
}
const req = ({ code = ACCESS_CODE, headers = { upgrade: 'websocket' }, method = 'GET' } = {}) =>
  new Request('https://vekil.test/v1/listen', { method, headers: { ...headers, ...(code ? { authorization: `Bearer ${code}` } : {}) } });

test('the provider socket is handed over; the key stays in a header, the phone stays unknown', async () => {
  const { handle, calls } = setup();
  const r = await handle(req({ headers: { upgrade: 'websocket', 'user-agent': 'Telefon', 'cf-connecting-ip': '1.2.3.4' } }), ENV);
  assert.equal(r.webSocket, socket);
  assert.equal(r.headers['x-voice-model'], LISTEN.model);
  assert.deepEqual(calls[0].init.headers, { upgrade: 'websocket', 'x-goog-api-key': ENV.GEMINI_API_KEY });
  assert.ok(!calls[0].url.includes(ENV.GEMINI_API_KEY));
});

test('no code, wrong method, no upgrade: nothing is opened', async () => {
  const { handle, calls } = setup();
  assert.equal((await handle(req({ code: null }), ENV)).status, 401);
  assert.equal((await handle(req({ method: 'POST' }), ENV)).status, 405);
  assert.equal((await handle(req({ headers: {} }), ENV)).status, 400);
  assert.equal((await handle(req(), { ACCESS_CODES: ACCESS_CODE })).status, 500);
  assert.equal(calls.length, 0);
});

test('provider trouble is told by a code only', async () => {
  const quota = setup(() => ({ status: 429 }));
  assert.equal((await (await quota.handle(req(), ENV)).json()).error, 'QUOTA_EXHAUSTED');
  const down = setup(() => { throw new Error('GIZLI'); });
  assert.equal((await (await down.handle(req(), ENV)).json()).error, 'PROVIDERS_UNAVAILABLE');
});

test('its rate limit is its own', async () => {
  const { handle } = setup();
  for (let i = 0; i < DEFAULT_CONFIG.listenRateLimit.maxRequests; i++) assert.equal((await handle(req(), ENV)).status, 101);
  assert.equal((await handle(req(), ENV)).status, 429);
});
