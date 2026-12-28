package tr.yasliasistan.speech.net

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import tr.yasliasistan.core.log.SafeLog

/** One open line; [send] returns false when it is closed. */
interface LiveLine {
    fun send(text: String): Boolean
    fun close()
}

interface LiveLineListener {
    /** [model]: the name the proxy told us. Background thread, like all of these. */
    fun onOpen(model: String)
    fun onMessage(text: String)

    /** Closed by the other side or broken; [quota]: the free allowance of this minute is used up. */
    fun onGone(quota: Boolean)
}

/**
 * The second and last class that opens network connections (see [HttpGateway]; checked by NetworkAccessTest):
 * the live line to our own proxy for the user's voice, used only with the separate consent for it. Same rules:
 * the address must be on [NetworkAllowlist], a generic User-Agent, no cookies, no redirects.
 */
class LiveGateway {
    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(4, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build()
    }

    fun open(url: String, bearer: String, listener: LiveLineListener): LiveLine {
        if (!NetworkAllowlist.isAllowed(url)) throw BlockedAddressException()
        val request = Request.Builder().url(url).header("User-Agent", "assistant-client").header("Authorization", "Bearer $bearer").build()
        val socket = client.newWebSocket(
            request,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val model = response.header("x-voice-model")
                    if (model == null) {
                        webSocket.cancel()
                        listener.onGone(quota = false)
                    } else {
                        listener.onOpen(model)
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) = listener.onMessage(text)
                override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) = listener.onMessage(bytes.utf8())
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(NORMAL, null)
                    // The provider's own words about the setup or the allowance; nothing of the talk.
                    if (code != NORMAL) SafeLog.event("Live", "closed $code ${reason.take(120)}")
                    listener.onGone(quota = code == TROUBLE && "quota" in reason)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = listener.onGone(quota = response?.code == 429)
            },
        )
        return object : LiveLine {
            override fun send(text: String) = socket.send(text)
            override fun close() {
                if (!socket.close(NORMAL, null)) socket.cancel()
            }
        }
    }

    private companion object {
        const val NORMAL = 1000
        const val TROUBLE = 1011
    }
}
