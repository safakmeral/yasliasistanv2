// Request pipeline: route -> access code -> rate limit -> body checks -> chain.
// Nothing here logs; request/response bodies are never written anywhere.
// Only the validated fields are forwarded; client headers (IP etc.) are not.

import { ACCESS_CODES_NAME, ADVISE_PATH, AGENT_PATH, DEFAULT_CONFIG, LISTEN_PATH, RESEARCH_PATH } from './config.js';
import { matchAccessCode, parseAccessCodes, readBearer } from './auth.js';
import { SlidingWindowLimiter } from './rateLimit.js';
import { validateRequestBody } from './validate.js';
import { runChain } from './chain.js';
import { errorResponse, successResponse } from './http.js';
import { openListening } from './listen.js';

async function readBody(request, limits) {
  const declared = Number(request.headers.get('content-length'));
  if (Number.isFinite(declared) && declared > limits.maxBodyBytes) return { tooLarge: true };
  const text = await request.text();
  if (new TextEncoder().encode(text).length > limits.maxBodyBytes) return { tooLarge: true };
  try {
    return { parsed: JSON.parse(text) };
  } catch {
    return { invalid: true };
  }
}

export function createHandler({
  fetchImpl = (url, init) => fetch(url, init),
  now = () => Date.now(),
  switchTo = (webSocket, headers) => new Response(null, { status: 101, webSocket, headers }),
  config = DEFAULT_CONFIG,
} = {}) {
  const doors = {
    [AGENT_PATH]: { config, limiter: new SlidingWindowLimiter(config.rateLimit) },
    [ADVISE_PATH]: { config: { ...config, ...config.advise }, limiter: new SlidingWindowLimiter(config.advise.rateLimit) },
    [RESEARCH_PATH]: { config: { ...config, ...config.research }, limiter: new SlidingWindowLimiter(config.research.rateLimit) },
    [LISTEN_PATH]: { config, limiter: new SlidingWindowLimiter(config.listenRateLimit) },
  };
  const deps = { fetchImpl, now, switchTo };

  return async function handle(request, env) {
    const path = new URL(request.url).pathname;
    if (!Object.hasOwn(doors, path)) return errorResponse('NOT_FOUND');
    const { config: used, limiter } = doors[path];
    const listening = path === LISTEN_PATH;
    const method = listening ? 'GET' : 'POST';
    if (request.method !== method) return errorResponse('METHOD_NOT_ALLOWED', {}, { allow: method });

    const codes = parseAccessCodes(env?.[ACCESS_CODES_NAME], config.limits.minAccessCodeLength);
    if (codes.length === 0) return errorResponse('SERVER_MISCONFIGURED');
    const codeIndex = await matchAccessCode(readBearer(request), codes);
    if (codeIndex < 0) return errorResponse('UNAUTHORIZED');

    const gate = limiter.take(`code:${codeIndex}`, now());
    if (!gate.allowed) {
      return errorResponse(
        'RATE_LIMITED',
        { retry_after_s: gate.retryAfterSec },
        { 'retry-after': String(gate.retryAfterSec) },
      );
    }

    if (listening) return openListening(request, env, deps, config);

    const contentType = request.headers.get('content-type') ?? '';
    if (!contentType.toLowerCase().startsWith('application/json')) {
      return errorResponse('UNSUPPORTED_MEDIA_TYPE');
    }
    const body = await readBody(request, used.limits);
    if (body.tooLarge) return errorResponse('PAYLOAD_TOO_LARGE');
    if (body.invalid) return errorResponse('INVALID_REQUEST');

    // `pick`: this one model alone, no other behind it.
    let chosen = used;
    if (body.parsed && Object.hasOwn(body.parsed, 'pick')) {
      const { pick, ...rest } = body.parsed;
      const step = Number.isInteger(pick) ? used.modelChain[pick] : undefined;
      if (!step) return errorResponse('INVALID_REQUEST', { field: 'pick' });
      chosen = { ...used, modelChain: [step], timeouts: { ...used.timeouts, againMs: undefined } };
      body.parsed = rest;
    }

    const checked = validateRequestBody(body.parsed, used.limits);
    if (!checked.ok) {
      return errorResponse(checked.code, checked.field ? { field: checked.field } : {});
    }

    const outcome = await runChain(checked.value, env, deps, chosen);
    if (!outcome.ok) return errorResponse(outcome.code, outcome.tried ? { tried: outcome.tried } : {});
    return successResponse(outcome);
  };
}
