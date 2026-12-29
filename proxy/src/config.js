// Single configuration point of the proxy (G-33). Model names live ONLY here,
// never in the Android app (V-22). Change the chain here and redeploy.

/** Version of the JSON contract between the app and the proxy. */
export const API_VERSION = 1;

/** One step on the phone's screen. */
export const AGENT_PATH = '/v1/agent';

/** The way to do something, looked up on the internet; same body, the answer is `{ text }`. */
export const RESEARCH_PATH = '/v1/research';

/** A stuck job thought over with everything that was seen; same body as a step, slower and more careful. */
export const ADVISE_PATH = '/v1/advise';

/** Live speech-to-text (WebSocket). */
export const LISTEN_PATH = '/v1/listen';
export const LISTEN = Object.freeze({
  model: 'models/gemini-transcribe-live-1',
  url: 'https://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent',
});

/**
 * Models that look at the screen and choose the next step (docs/olcum/yeni-beyin-2026-12-28.md). Each is tried in
 * order; the next one is used on any failure: 429, 4xx, 5xx, timeout, invalid JSON. Gemini quota is per model, so
 * chaining Gemini models adds capacity. `pick` in the request asks one of them alone (measurements).
 */
export const MODEL_CHAIN = Object.freeze([
  Object.freeze({ provider: 'gemini', model: 'gemini-3.5-flash-lite', thinkingLevel: 'low' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.1-flash-lite', thinkingLevel: 'low' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.5-flash-lite', thinkingLevel: 'minimal' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.1-flash-lite', thinkingLevel: 'minimal' }),
  Object.freeze({ provider: 'groq', model: 'openai/gpt-oss-120b', reasoningEffort: 'low' }),
]);

/** The same quick models with time to think: the larger ones of the free allowance did not answer (28.12.2026). */
export const ADVISE_CHAIN = Object.freeze([
  Object.freeze({ provider: 'gemini', model: 'gemini-3.5-flash-lite', thinkingLevel: 'high' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.1-flash-lite', thinkingLevel: 'high' }),
  Object.freeze({ provider: 'groq', model: 'openai/gpt-oss-120b', reasoningEffort: 'medium' }),
]);

/**
 * Models that search the web themselves; searching rules out the enforced JSON schema, so they answer in words.
 * Google's own search is not in the free allowance of our Gemini models (tried 29.12.2026: 404 and 429).
 */
export const RESEARCH_CHAIN = Object.freeze([
  Object.freeze({ provider: 'groq', model: 'openai/gpt-oss-120b', reasoningEffort: 'low', search: true }),
  Object.freeze({ provider: 'groq', model: 'openai/gpt-oss-20b', reasoningEffort: 'low', search: true }),
  // Now and then such a model garbles its own search call (400); the same question succeeds the next time.
  Object.freeze({ provider: 'groq', model: 'openai/gpt-oss-120b', reasoningEffort: 'low', search: true }),
]);

/** Provider base URLs (official public APIs). */
export const PROVIDER_URLS = Object.freeze({
  gemini: 'https://generativelanguage.googleapis.com/v1beta/models',
  groq: 'https://api.groq.com/openai/v1/chat/completions',
});

/** Name of the secret (environment variable) that holds each provider key. */
export const PROVIDER_KEY_NAMES = Object.freeze({
  gemini: 'GEMINI_API_KEY',
  groq: 'GROQ_API_KEY',
});

/** Secret holding the access code(s), comma separated (to allow rotation). */
export const ACCESS_CODES_NAME = 'ACCESS_CODES';

export const LIMITS = Object.freeze({
  /** Screens are read whole, so the texts are long. */
  maxBodyBytes: 96 * 1024,
  maxSystemChars: 16_000,
  maxUserChars: 60_000,
  maxSchemaBytes: 8 * 1024,
  maxSchemaDepth: 24,
  minAccessCodeLength: 12,
  /** Longest run of base64-like characters allowed in any text (binary guard). */
  maxBase64Run: 200,
});

/** Abuse guard only (V-19), per access code. A task is many quick steps; a person never reaches this. */
export const RATE_LIMIT = Object.freeze({ maxRequests: 90, windowMs: 60_000, maxTrackedKeys: 100 });

/** Looking something up is rare. */
export const RESEARCH_RATE_LIMIT = Object.freeze({ maxRequests: 10, windowMs: 60_000, maxTrackedKeys: 100 });

/** Listening turns are short and many; still far above what one person needs. */
export const LISTEN_RATE_LIMIT = Object.freeze({ maxRequests: 40, windowMs: 60_000, maxTrackedKeys: 100 });

export const TIMEOUTS = Object.freeze({
  attemptMs: 9_000,
  totalMs: 18_000,
  /** No answer after this long: the next model is asked as well, and the first good answer counts. */
  hedgeMs: 2_000,
  /** Do not start a new attempt with less time than this left. */
  minAttemptMs: 1_000,
  /** All of them refused at once (a short overload): this long a pause, then the chain once more. */
  againMs: 700,
});

export const RESEARCH_TIMEOUTS = Object.freeze({ attemptMs: 12_000, totalMs: 18_000, hedgeMs: 6_000, minAttemptMs: 1_000 });

export const ADVISE_TIMEOUTS = Object.freeze({ attemptMs: 15_000, totalMs: 21_000, hedgeMs: 6_000, minAttemptMs: 1_000, againMs: 700 });

export const DEFAULT_CONFIG = Object.freeze({
  listen: LISTEN,
  modelChain: MODEL_CHAIN,
  providerUrls: PROVIDER_URLS,
  limits: LIMITS,
  rateLimit: RATE_LIMIT,
  listenRateLimit: LISTEN_RATE_LIMIT,
  timeouts: TIMEOUTS,
  advise: Object.freeze({ modelChain: ADVISE_CHAIN, rateLimit: RESEARCH_RATE_LIMIT, timeouts: ADVISE_TIMEOUTS }),
  research: Object.freeze({ modelChain: RESEARCH_CHAIN, rateLimit: RESEARCH_RATE_LIMIT, timeouts: RESEARCH_TIMEOUTS }),
});
