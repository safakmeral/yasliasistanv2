import test from 'node:test';
import assert from 'node:assert/strict';
import { createHandler } from '../src/handler.js';
import { AGENT_CHAIN } from '../src/config.js';

const env = { ACCESS_CODES: 'deneme-kodu-123456', GEMINI_API_KEY: 'g', GROQ_API_KEY: 'q' };
const ask = (path, body) => new Request(`https://x${path}`, {
  method: 'POST',
  headers: { 'content-type': 'application/json', authorization: 'Bearer deneme-kodu-123456' },
  body: JSON.stringify({ v: 1, system: 's', user: 'u', schema: { type: 'object' }, ...body }),
});
const setup = (status = 200) => {
  const asked = [];
  const fetchImpl = async (url) => {
    asked.push(url);
    return new Response(JSON.stringify({ candidates: [{ content: { parts: [{ text: '{"a":1}' }] } }] }), { status });
  };
  return { asked, handle: createHandler({ fetchImpl }) };
};

test('the agent door asks its own first model', async () => {
  const { asked, handle } = setup();
  const res = await handle(ask('/v1/agent', {}), env);
  assert.equal(res.status, 200);
  assert.ok(asked[0].includes(AGENT_CHAIN[0].model));
});

test('pick asks one model alone, also when it fails', async () => {
  const { asked, handle } = setup(500);
  const res = await handle(ask('/v1/agent', { pick: 2 }), env);
  assert.equal(res.status, 503);
  assert.equal(asked.length, 1);
  assert.ok(asked[0].includes(AGENT_CHAIN[2].model));
});

test('pick out of range or at the other door is refused', async () => {
  const { handle } = setup();
  assert.equal((await handle(ask('/v1/agent', { pick: 99 }), env)).status, 400);
  assert.equal((await handle(ask('/v1/generate', { pick: 0 }), env)).status, 400);
});

test('long screens pass only at the agent door', async () => {
  const { handle } = setup();
  const user = 'ekran satiri '.repeat(3000);
  assert.equal((await handle(ask('/v1/agent', { user }), env)).status, 200);
  assert.notEqual((await handle(ask('/v1/generate', { user }), env)).status, 200);
});
