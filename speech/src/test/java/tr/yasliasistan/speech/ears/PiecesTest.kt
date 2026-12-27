package tr.yasliasistan.speech.ears

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tr.yasliasistan.speech.recognition.AudioFeed

class PiecesTest {
    private val feed = AudioFeed(100_000)
    private val pieces = Pieces(feed)
    private val log = mutableListOf<String>()
    private val out = object : Pieces.Out {
        override var open = true
        override fun begin() { log += "begin" }
        override fun sound(bytes: ByteArray, length: Int) { log += "${length / 2}" }
        override fun end() { log += "end" }
    }

    private fun hear(samples: Int) = feed.append(ShortArray(samples) { 1 }, samples)

    @Test
    fun onlyTheSpokenPartsAreSent() {
        hear(1000)
        pieces.begin(800)
        hear(500)
        pieces.end(1500)
        hear(2000)
        pieces.begin(3000)
        pieces.begin(3100) // still the same piece
        hear(100)
        pieces.finish()
        pieces.begin(3500)
        pieces.send(out, ByteArray(1000))
        assertEquals(listOf("begin", "500", "200", "end", "begin", "500", "100", "end"), log)
    }

    @Test
    fun aPieceNeverRepeatsWhatWasSent() {
        hear(1000)
        pieces.begin(0)
        pieces.end(900)
        pieces.begin(500)
        pieces.finish()
        pieces.send(out, ByteArray(4000))
        assertEquals(listOf("begin", "900", "end", "begin", "100", "end"), log)
    }

    @Test
    fun aVoiceTooSoftForTheDetectorGoesAsAWhole() {
        hear(700)
        pieces.finish()
        pieces.send(out, ByteArray(4000))
        assertEquals(listOf("begin", "700", "end"), log)
    }

    @Test
    fun theRequestsAreWhatTheServiceExpects() {
        val setup = LiveProtocol.setup("models/x", listOf("Liva"))
        listOf("\"languageCodes\":[\"tr-TR\"]", "\"customVocabulary\":[\"Liva\"]", "\"disabled\":true", "\"model\":\"models/x\"").forEach { assertTrue(it, it in setup) }
        assertTrue("\"data\":\"AQI=\"" in LiveProtocol.sound(byteArrayOf(1, 2, 3), 2))
        assertTrue(LiveProtocol.read("""{"setupComplete":{}}""").ready)
        assertEquals("Merhaba.", LiveProtocol.read("""{"serverContent":{"inputTranscription":{"text":"Merhaba."}}}""").words)
        assertTrue(LiveProtocol.read("""{"serverContent":{"generationComplete":true}}""").over)
        assertFalse(LiveProtocol.read("bozuk").over)
    }
}
