// Runs the model chain: first good answer wins. Quota, 5xx, timeout, refusal, invalid JSON and an answer
// without the fields the app asked for all move on to the next step; a slow step gets company (hedgeMs).

import { PROVIDER_KEY_NAMES } from './config.js';
import { buildGeminiRequest, extractGeminiText } from './providers/gemini.js';
import { buildGroqRequest, extractGroqText } from './providers/groq.js';

const ADAPTERS = Object.freeze({
  gemini: { build: buildGeminiRequest, extract: extractGeminiText },
  groq: { build: buildGroqRequest, extract: extractGroqText },
});

class TimeoutError extends Error {}

/** Maps a provider HTTP status to an outcome kind. */
export function classifyStatus(status) {
  if (status === 429) return 'quota';
  if (status >= 500) return 'unavailable';
  return 'rejected';
}

function parseObject(text) {
  try {
    const value = JSON.parse(text);
    return typeof value === 'object' && value !== null && !Array.isArray(value) ? value : null;
  } catch {
    return null;
  }
}

/** An answer that lacks a field the app's schema requires is of no use to it. */
function isComplete(value, schema) {
  const required = Array.isArray(schema?.required) ? schema.required : [];
  return required.every((key) => Object.hasOwn(value, key));
}

async function attempt(adapter, url, init, fetchImpl, signal, schema, search) {
  const res = await fetchImpl(url, { ...init, signal });
  if (!res.ok) {
    try { await res.body?.cancel(); } catch { /* ignore */ }
    return { kind: classifyStatus(res.status), status: res.status };
  }
  let data;
  try {
    data = await res.json();
  } catch {
    return { kind: 'unavailable' };
  }
  const text = adapter.extract(data);
  // Models that search the web answer in words.
  const value = text === null ? null : search ? { text } : parseObject(text);
  return value === null || !isComplete(value, schema) ? { kind: 'unavailable' } : { kind: 'ok', value };
}

/** One provider call bounded by timeoutMs (covers headers and body). */
async function callStep(step, request, apiKey, deps, timeoutMs, config, stopped) {
  const adapter = ADAPTERS[step.provider];
  const { url, init } = adapter.build(step, request, apiKey, config.providerUrls[step.provider]);
  const controller = new AbortController();
  stopped.push(() => controller.abort());
  let timer;
  const timeout = new Promise((_, reject) => {
    timer = setTimeout(() => {
      controller.abort();
      reject(new TimeoutError());
    }, timeoutMs);
  });
  try {
    return await Promise.race([
      attempt(adapter, url, init, deps.fetchImpl, controller.signal, request.schema, step.search),
      timeout,
    ]);
  } catch {
    // Timeout or network error: never inspect or forward the error text.
    return { kind: 'unavailable' };
  } finally {
    clearTimeout(timer);
  }
}

/**
 * Returns { ok:true, result, provider, model, attempts }
 * or { ok:false, code, tried } (tried: provider status of each attempt, 0 = no usable answer) with code QUOTA_EXHAUSTED | PROVIDERS_UNAVAILABLE |
 * UPSTREAM_REJECTED | SERVER_MISCONFIGURED.
 */
export async function runChain(request, env, deps, config) {
  const deadline = deps.now() + config.timeouts.totalMs;
  const hedgeMs = config.timeouts.hedgeMs ?? Infinity;
  const steps = config.modelChain
    .map((step) => ({ step, apiKey: env?.[PROVIDER_KEY_NAMES[step.provider]] }))
    .filter(({ apiKey }) => typeof apiKey === 'string' && apiKey.length > 0);
  if (steps.length === 0) return { ok: false, code: 'SERVER_MISCONFIGURED' };

  const again = config.timeouts.againMs;
  const most = again === undefined ? steps.length : steps.length * 2;
  const outcomes = [];
  const tried = [];
  const running = new Map();
  const stopped = [];
  let attempts = 0;

  /** Starts the next model; false when there is none or no time for it. */
  const startNext = () => {
    if (attempts >= most) return false;
    const remaining = deadline - deps.now();
    if (remaining < config.timeouts.minAttemptMs) {
      outcomes.push('unavailable');
      return false;
    }
    const { step, apiKey } = steps[attempts % steps.length];
    const id = attempts++;
    const timeoutMs = Math.min(config.timeouts.attemptMs, remaining);
    running.set(id, callStep(step, request, apiKey, deps, timeoutMs, config, stopped).then((outcome) => ({ id, step, outcome })));
    return true;
  };

  startNext();
  while (running.size > 0) {
    let timer;
    const waits = [...running.values()];
    // One more model at most stands by a slow one.
    if (running.size === 1 && attempts < most && Number.isFinite(hedgeMs)) {
      waits.push(new Promise((resolve) => { timer = setTimeout(() => resolve(null), hedgeMs); }));
    }
    const done = await Promise.race(waits);
    clearTimeout(timer);
    if (done === null) {
      if (!startNext()) await Promise.race(running.values());
      continue;
    }
    running.delete(done.id);
    if (done.outcome.kind === 'ok') {
      stopped.forEach((stop) => stop());
      return { ok: true, result: done.outcome.value, provider: done.step.provider, model: done.step.model, attempts };
    }
    outcomes.push(done.outcome.kind);
    tried.push(done.outcome.status ?? 0);
    if (running.size === 0) {
      if (attempts === steps.length) {
        // An empty allowance or a refusal does not change in a second; an overload does.
        if (!outcomes.includes('unavailable')) break;
        if (most > attempts) await new Promise((resolve) => { setTimeout(resolve, again); });
      }
      startNext();
    }
  }
  if (outcomes.every((k) => k === 'rejected')) return { ok: false, code: 'UPSTREAM_REJECTED', tried };
  const allQuota = outcomes.every((k) => k === 'quota');
  return { ok: false, code: allQuota ? 'QUOTA_EXHAUSTED' : 'PROVIDERS_UNAVAILABLE', tried };
}
