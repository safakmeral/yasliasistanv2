// Live speech-to-text: hands the phone's WebSocket over to Google's streaming transcription model.
// The Worker only opens the door (access code, rate limit, API key) and returns the provider's socket as it is:
// the sound and the words pass through Cloudflare without being read, kept or logged here.
// The model name stays in config.js; the phone learns it from a response header and writes the setup message.

import { PROVIDER_KEY_NAMES } from './config.js';
import { errorResponse } from './http.js';

export async function openListening(request, env, deps, config) {
  if ((request.headers.get('upgrade') ?? '').toLowerCase() !== 'websocket') return errorResponse('INVALID_REQUEST');
  const apiKey = env?.[PROVIDER_KEY_NAMES.gemini];
  if (typeof apiKey !== 'string' || apiKey.length === 0) return errorResponse('SERVER_MISCONFIGURED');
  let upstream;
  try {
    // Only these headers travel: nothing about the phone or its address.
    upstream = await deps.fetchImpl(config.listen.url, { headers: { upgrade: 'websocket', 'x-goog-api-key': apiKey } });
  } catch {
    return errorResponse('PROVIDERS_UNAVAILABLE');
  }
  if (!upstream.webSocket) return errorResponse(upstream.status === 429 ? 'QUOTA_EXHAUSTED' : 'PROVIDERS_UNAVAILABLE');
  return deps.switchTo(upstream.webSocket, { 'x-voice-model': config.listen.model });
}
