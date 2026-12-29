import { test } from 'node:test';
import assert from 'node:assert/strict';
import { runChain, classifyStatus } from '../src/chain.js';
import { ENV, SCHEMA, TEST_CONFIG, fakeFetch, geminiOk, groqOk, status } from './helpers.js';

const REQ = { system: 'sistem', user: '[KISI_1] ara', schema: SCHEMA };
const MODEL_CHAIN = TEST_CONFIG.modelChain;
const deps = (fetchImpl) => ({ fetchImpl, now: () => Date.now() });
const fastConfig = {
  ...TEST_CONFIG,
  timeouts: { attemptMs: 50, totalMs: 1_000, minAttemptMs: 10 },
};

test('status classification', () => {
  assert.equal(classifyStatus(429), 'quota');
  assert.equal(classifyStatus(500), 'unavailable');
  assert.equal(classifyStatus(503), 'unavailable');
  assert.equal(classifyStatus(400), 'rejected');
  assert.equal(classifyStatus(403), 'rejected');
});

test('first model answers: thought parts dropped, one call', async () => {
  const f = fakeFetch({ 'gemini-3.5-flash-lite': () => geminiOk({ geri_okuma: 'tamam' }) });
  const r = await runChain(REQ, ENV, deps(f), TEST_CONFIG);
  assert.deepEqual(r, {
    ok: true, result: { geri_okuma: 'tamam' }, provider: 'gemini', model: 'gemini-3.5-flash-lite', attempts: 1,
  });
});

test('Gemini request: temperature 0, minimal thinking, JSON schema, key only in header', async () => {
  const f = fakeFetch({ 'gemini-3.5-flash-lite': () => geminiOk({ geri_okuma: 'x' }) });
  await runChain(REQ, ENV, deps(f), TEST_CONFIG);
  const { url, init } = f.calls[0];
  assert.ok(url.startsWith('https://generativelanguage.googleapis.com/'));
  assert.ok(!url.includes(ENV.GEMINI_API_KEY));
  const body = JSON.parse(init.body);
  assert.equal(body.generationConfig.temperature, 0);
  assert.equal(body.generationConfig.thinkingConfig.thinkingLevel, 'minimal');
  assert.equal(body.generationConfig.responseMimeType, 'application/json');
  assert.deepEqual(body.generationConfig.responseJsonSchema, SCHEMA);
  assert.equal(init.headers['x-goog-api-key'], ENV.GEMINI_API_KEY);
});

test('Gemini quota on both models -> Groq 120b with same schema', async () => {
  const f = fakeFetch({
    'gemini-3.5-flash-lite': () => status(429),
    'gemini-3.1-flash-lite': () => status(429),
    'openai/gpt-oss-120b': () => groqOk({ geri_okuma: 'groq' }),
  });
  const r = await runChain(REQ, ENV, deps(f), TEST_CONFIG);
  assert.equal(r.ok, true);
  assert.equal(r.provider, 'groq');
  assert.equal(r.attempts, 3);
  const body = JSON.parse(f.calls[2].init.body);
  assert.equal(body.temperature, 0);
  assert.equal(body.reasoning_effort, 'low');
  assert.equal(body.include_reasoning, false);
  assert.deepEqual(body.response_format.json_schema.schema, SCHEMA);
  assert.equal(body.response_format.json_schema.strict, true);
});

test('5xx, network error, timeout and invalid JSON each move to the next model', async () => {
  const f = fakeFetch({
    'gemini-3.5-flash-lite': () => status(503),
    'gemini-3.1-flash-lite': () => 'throw',
    'openai/gpt-oss-120b': () => 'hang',
    'openai/gpt-oss-20b': () => new Response(JSON.stringify({ choices: [{ message: { content: 'not json' } }] })),
  });
  const r = await runChain(REQ, ENV, deps(f), fastConfig);
  assert.deepEqual(r, { ok: false, code: 'PROVIDERS_UNAVAILABLE', tried: [503, 0, 0, 0, 500] });
  assert.equal(f.calls.length, MODEL_CHAIN.length);
});

test('all models out of quota -> QUOTA_EXHAUSTED', async () => {
  const all429 = Object.fromEntries(MODEL_CHAIN.map((s) => [s.model, () => status(429)]));
  const f = fakeFetch(all429);
  assert.deepEqual(await runChain(REQ, ENV, deps(f), TEST_CONFIG), { ok: false, code: 'QUOTA_EXHAUSTED', tried: [429, 429, 429, 429, 429] });
});

test('a model that refuses the request does not stop the others', async () => {
  const f = fakeFetch({
    'gemini-3.5-flash-lite': () => status(503),
    'gemini-3.1-flash-lite': () => status(400),
    'openai/gpt-oss-120b': () => groqOk({ geri_okuma: 'groq' }),
  });
  const r = await runChain(REQ, ENV, deps(f), TEST_CONFIG);
  assert.equal(r.model, 'openai/gpt-oss-120b');
});

test('refused by every model -> UPSTREAM_REJECTED', async () => {
  const f = fakeFetch(Object.fromEntries(MODEL_CHAIN.map((s) => [s.model, () => status(400)])));
  assert.deepEqual(await runChain(REQ, ENV, deps(f), TEST_CONFIG), { ok: false, code: 'UPSTREAM_REJECTED', tried: [400, 400, 400, 400, 400] });
  assert.equal(f.calls.length, MODEL_CHAIN.length);
});

test('JSON array or empty output is invalid', async () => {
  const f = fakeFetch({
    'gemini-3.5-flash-lite': () => new Response(JSON.stringify({ candidates: [{ content: { parts: [{ text: '[1]' }] } }] })),
    'gemini-3.1-flash-lite': () => new Response(JSON.stringify({ candidates: [{ finishReason: 'SAFETY' }] })),
    'openai/gpt-oss-120b': () => groqOk({ geri_okuma: 'ok' }),
  });
  const r = await runChain(REQ, ENV, deps(f), TEST_CONFIG);
  assert.equal(r.model, 'openai/gpt-oss-120b');
});

test('missing Groq key: only Gemini steps run', async () => {
  const f = fakeFetch({});
  const r = await runChain(REQ, { GEMINI_API_KEY: 'k' }, deps(f), TEST_CONFIG);
  assert.equal(r.code, 'PROVIDERS_UNAVAILABLE');
  assert.deepEqual(f.calls.map((c) => c.model), ['gemini-3.5-flash-lite', 'gemini-3.1-flash-lite', 'gemini-3.6-flash']);
});

test('no provider keys -> SERVER_MISCONFIGURED, no calls', async () => {
  const f = fakeFetch({});
  assert.deepEqual(await runChain(REQ, {}, deps(f), TEST_CONFIG), { ok: false, code: 'SERVER_MISCONFIGURED' });
  assert.equal(f.calls.length, 0);
});

test('total deadline stops further attempts', async () => {
  const hang = () => 'hang';
  const f = fakeFetch(Object.fromEntries(MODEL_CHAIN.map((s) => [s.model, hang])));
  const cfg = { ...TEST_CONFIG, timeouts: { attemptMs: 60, totalMs: 100, minAttemptMs: 50 } };
  const started = Date.now();
  const r = await runChain(REQ, ENV, deps(f), cfg);
  assert.equal(r.code, 'PROVIDERS_UNAVAILABLE');
  assert.ok(f.calls.length < 4);
  assert.ok(Date.now() - started < 1_000);
});

test('a slow model gets company and the first good answer counts', async () => {
  const cfg = { ...TEST_CONFIG, timeouts: { attemptMs: 2_000, totalMs: 3_000, minAttemptMs: 10, hedgeMs: 30 } };
  const f = fakeFetch({ 'gemini-3.5-flash-lite': () => 'hang', 'gemini-3.1-flash-lite': () => geminiOk({ geri_okuma: 'ikinci' }) });
  const started = Date.now();
  const r = await runChain(REQ, ENV, deps(f), cfg);
  assert.equal(r.model, 'gemini-3.1-flash-lite');
  assert.equal(r.attempts, 2);
  assert.ok(Date.now() - started < 1_000);
});

test('at most two models run at the same time', async () => {
  const cfg = { ...TEST_CONFIG, timeouts: { attemptMs: 120, totalMs: 200, minAttemptMs: 100, hedgeMs: 10 } };
  const f = fakeFetch(Object.fromEntries(MODEL_CHAIN.map((s) => [s.model, () => 'hang'])));
  const r = await runChain(REQ, ENV, deps(f), cfg);
  assert.equal(r.code, 'PROVIDERS_UNAVAILABLE');
  assert.equal(f.calls.length, 2);
});

test('an answer without a required field moves to the next model', async () => {
  const f = fakeFetch({ 'gemini-3.5-flash-lite': () => geminiOk({ baska: 1 }), 'gemini-3.1-flash-lite': () => geminiOk({ geri_okuma: 'tam' }) });
  const r = await runChain(REQ, ENV, deps(f), TEST_CONFIG);
  assert.equal(r.result.geri_okuma, 'tam');
});

test('a short overload of all models is waited out once', async () => {
  let calls = 0;
  const busy = () => (++calls <= MODEL_CHAIN.length ? status(503) : geminiOk({ geri_okuma: 'sonra' }));
  const f = fakeFetch(Object.fromEntries(MODEL_CHAIN.map((s) => [s.model, busy])));
  const r = await runChain(REQ, ENV, deps(f), { ...TEST_CONFIG, timeouts: { ...TEST_CONFIG.timeouts, againMs: 20 } });
  assert.equal(r.result.geri_okuma, 'sonra');
  assert.equal(r.attempts, MODEL_CHAIN.length + 1);
});

test('an empty allowance is not asked twice', async () => {
  const f = fakeFetch(Object.fromEntries(MODEL_CHAIN.map((s) => [s.model, () => status(429)])));
  const r = await runChain(REQ, ENV, deps(f), { ...TEST_CONFIG, timeouts: { ...TEST_CONFIG.timeouts, againMs: 20 } });
  assert.equal(r.code, 'QUOTA_EXHAUSTED');
  assert.equal(f.calls.length, MODEL_CHAIN.length);
});
