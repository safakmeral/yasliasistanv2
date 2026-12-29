import test from 'node:test';
import assert from 'node:assert/strict';
import { createHandler } from '../src/handler.js';
import { ADVISE_CHAIN, MODEL_CHAIN, RESEARCH_CHAIN } from '../src/config.js';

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
  assert.ok(asked[0].includes(MODEL_CHAIN[0].model));
});

test('a stuck job is thought over by models with time to think', async () => {
  const sent = [];
  const fetchImpl = async (url, init) => {
    sent.push(JSON.parse(init.body));
    return new Response(JSON.stringify({ candidates: [{ content: { parts: [{ text: '{"a":1}' }] } }] }));
  };
  const res = await createHandler({ fetchImpl })(ask('/v1/advise', {}), env);
  assert.equal(res.status, 200);
  assert.equal(sent[0].generationConfig.thinkingConfig.thinkingLevel, ADVISE_CHAIN[0].thinkingLevel);
});

test('pick asks one model alone, also when it fails', async () => {
  const { asked, handle } = setup(500);
  const res = await handle(ask('/v1/agent', { pick: 2 }), env);
  assert.equal(res.status, 503);
  assert.equal(asked.length, 1);
  assert.ok(asked[0].includes(MODEL_CHAIN[2].model));
});

test('pick out of range is refused', async () => {
  const { handle } = setup();
  assert.equal((await handle(ask('/v1/agent', { pick: 99 }), env)).status, 400);
});

test('long screens pass', async () => {
  const { handle } = setup();
  assert.equal((await handle(ask('/v1/agent', { user: 'ekran satiri '.repeat(3000) }), env)).status, 200);
});

test('research searches the web and answers in words', async () => {
  for (const pick of RESEARCH_CHAIN.keys()) {
    const sent = [];
    const answer = { choices: [{ message: { content: 'Önce Ayarlar' } }] };
    const handle = createHandler({ fetchImpl: async (url, init) => { sent.push(JSON.parse(init.body)); return new Response(JSON.stringify(answer)); } });
    const res = await handle(ask('/v1/research', { pick, schema: { type: 'object', required: ['text'] } }), env);
    assert.deepEqual((await res.json()).result, { text: 'Önce Ayarlar' });
    assert.equal(sent[0].tools.length, 1);
    assert.ok(!sent[0].response_format);
  }
  assert.ok(RESEARCH_CHAIN.every((s) => s.search));
});
