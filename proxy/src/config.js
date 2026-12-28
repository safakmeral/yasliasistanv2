// Single configuration point of the proxy (G-33). Model names live ONLY here,
// never in the Android app (V-22). Change the chain here and redeploy.

/** Version of the JSON contract between the app and the proxy. */
export const API_VERSION = 1;

/** The only endpoint. */
export const ENDPOINT_PATH = '/v1/generate';

/** One step on the phone's screen: same body, its own models and larger texts. */
export const AGENT_PATH = '/v1/agent';

/** Live speech-to-text (WebSocket). */
export const LISTEN_PATH = '/v1/listen';
export const LISTEN = Object.freeze({
  model: 'models/gemini-transcribe-live-1',
  url: 'https://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent',
});

/**
 * Fallback chain (docs/DOGRULAMALAR.md section 5). Each step is tried in order;
 * the next one is used on any failure: 429, 5xx, timeout, invalid JSON, and since 27.12.2026 also when a model
 * refuses the request (4xx): what one model refuses another often accepts.
 * Gemini quota is per model, so chaining Gemini models adds capacity. Measured 27.12.2026 with our own commands
 * (docs/olcum/bulut-modelleri-2026-12-27.md): 3.1-flash-lite is as good and as quick as 3.5-flash-lite; 3.6-flash
 * has about 20 free requests a day, so it comes last; 3.7-flash and 3.8-flash gave no answer within 12 s.
 */
export const MODEL_CHAIN = Object.freeze([
  Object.freeze({ provider: 'gemini', model: 'gemini-3.5-flash-lite', thinkingLevel: 'minimal' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.1-flash-lite', thinkingLevel: 'minimal' }),
  Object.freeze({ provider: 'groq', model: 'openai/gpt-oss-120b', reasoningEffort: 'low' }),
  Object.freeze({ provider: 'groq', model: 'openai/gpt-oss-20b', reasoningEffort: 'low' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.6-flash', thinkingLevel: 'minimal' }),
]);

/**
 * Models that look at the screen and choose the next step (docs/olcum/yeni-beyin-2026-12-28.md). The first one
 * that answers counts; `pick` in the request asks one of them alone (measurements).
 */
export const AGENT_CHAIN = Object.freeze([
  Object.freeze({ provider: 'gemini', model: 'gemini-3.5-flash-lite', thinkingLevel: 'low' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.1-flash-lite', thinkingLevel: 'low' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.5-flash-lite', thinkingLevel: 'minimal' }),
  Object.freeze({ provider: 'gemini', model: 'gemini-3.1-flash-lite', thinkingLevel: 'minimal' }),
  Object.freeze({ provider: 'groq', model: 'openai/gpt-oss-120b', reasoningEffort: 'low' }),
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

/** Screens are read whole, so the agent's texts are longer. */
export const AGENT_LIMITS = Object.freeze({ maxBodyBytes: 96 * 1024, maxSystemChars: 16_000, maxUserChars: 60_000 });

/** A task is many quick steps. */
export const AGENT_RATE_LIMIT = Object.freeze({ maxRequests: 90, windowMs: 60_000, maxTrackedKeys: 100 });

/** Later models are asked only when the first is really slow: every step costs free allowance. */
export const AGENT_TIMEOUTS = Object.freeze({ attemptMs: 9_000, totalMs: 18_000, hedgeMs: 2_000, minAttemptMs: 1_000 });

export const LIMITS = Object.freeze({
  maxBodyBytes: 32 * 1024,
  maxSystemChars: 8000,
  maxUserChars: 16000,
  maxSchemaBytes: 8 * 1024,
  maxSchemaDepth: 24,
  minAccessCodeLength: 12,
  /** Longest run of base64-like characters allowed in any text (binary guard). */
  maxBase64Run: 200,
});

/**
 * Short-window abuse guard only (V-19): 20 requests per minute per access code.
 * A person talking to the assistant never reaches this.
 */
export const RATE_LIMIT = Object.freeze({
  maxRequests: 20,
  windowMs: 60_000,
  maxTrackedKeys: 100,
});

/** Listening turns are short and many; still far above what one person needs. */
export const LISTEN_RATE_LIMIT = Object.freeze({ maxRequests: 40, windowMs: 60_000, maxTrackedKeys: 100 });

/** Short timeouts (speed principle, V-06). */
export const TIMEOUTS = Object.freeze({
  attemptMs: 6_000,
  totalMs: 15_000,
  /** No answer after this long: the next model is asked as well, and the first good answer counts. */
  hedgeMs: 2_200,
  /** Do not start a new attempt with less time than this left. */
  minAttemptMs: 1_000,
});

export const DEFAULT_CONFIG = Object.freeze({
  listen: LISTEN,
  modelChain: MODEL_CHAIN,
  agent: Object.freeze({ modelChain: AGENT_CHAIN, limits: Object.freeze({ ...LIMITS, ...AGENT_LIMITS }), timeouts: AGENT_TIMEOUTS, rateLimit: AGENT_RATE_LIMIT }),
  providerUrls: PROVIDER_URLS,
  limits: LIMITS,
  rateLimit: RATE_LIMIT,
  listenRateLimit: LISTEN_RATE_LIMIT,
  timeouts: TIMEOUTS,
});
