package tr.yasliasistan.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * G-15 (replaces UD-1's "no INTERNET permission" check): the app may reach the network only
 * through speech/net/HttpGateway.kt and LiveGateway.kt (the consented voice line), which allow only NetworkAllowlist hosts (unit-tested in
 * :speech). Any other network API in the app's own code (main sources of :app, :speech, :core)
 * fails this test, so a new connection cannot slip past the allowlist unnoticed.
 */
class NetworkAccessTest {

    private val networkApis = Regex(
        """\bopenConnection\b|\bHttps?URLConnection\b|java\.net\.(URL|Socket|ServerSocket|DatagramSocket)\b|""" +
            """\bokhttp3\b|\bDownloadManager\b|\bWebView\b|\bopenStream\s*\(|\bio\.ktor\b|\bRetrofit\b""",
    )

    private val gateway = "speech/src/main/java/tr/yasliasistan/speech/net/HttpGateway.kt"
    private val live = "speech/src/main/java/tr/yasliasistan/speech/net/LiveGateway.kt"

    private val projectRoot: File by lazy {
        // Gradle runs unit tests from the module directory (app/).
        val root = File("..").canonicalFile
        assertTrue("Run through Gradle from the :app module", File(root, "settings.gradle.kts").isFile)
        root
    }

    private fun sources(): List<File> = listOf("app", "speech", "core").flatMap { module ->
        File(projectRoot, "$module/src/main").walkTopDown()
            .filter { it.isFile && it.extension in setOf("kt", "java") }
            .toList()
    }

    private fun relative(file: File) = file.relativeTo(projectRoot).invariantSeparatorsPath

    @Test
    fun onlyTheGatewayUsesNetworkApis() {
        val users = sources().filter { networkApis.containsMatchIn(it.readText()) }.map(::relative)
        assertEquals(listOf(gateway, live), users)
    }

    /** 27.12.2026: the user's voice, with its own consent, over a WebSocket to our own proxy. */
    @Test
    fun theLiveLineChecksTheAllowlistToo() {
        val text = File(projectRoot, live).readText()
        assertTrue(text.indexOf("NetworkAllowlist.isAllowed(url)") in 0 until text.indexOf("newWebSocket("))
        assertEquals(1, Regex("newWebSocket\\(").findAll(text).count())
        assertTrue("followRedirects(false)" in text)
        val cloud = File(projectRoot, "app/src/main/java/tr/yasliasistan/app/cloud/AppCloud.kt").readText()
        assertTrue("the voice needs its own consent", Regex("LiveHearing\\.access = \\{\\s+if \\(AppConsents\\.isGranted\\(ConsentPurpose\\.VOICE_TRANSFER\\)\\)").containsMatchIn(cloud))
        val setters = sources().filter { "LiveHearing.access =" in it.readText() }.map(::relative)
        assertEquals(listOf("app/src/main/java/tr/yasliasistan/app/cloud/AppCloud.kt"), setters)
    }

    @Test
    fun gatewayChecksTheAllowlistBeforeConnecting() {
        val text = File(projectRoot, gateway).readText()
        val check = text.indexOf("NetworkAllowlist.isAllowed(current)")
        val connect = text.indexOf("openConnection()")
        assertTrue("allowlist check missing", check >= 0)
        assertTrue("allowlist must be checked before connecting", check in 0 until connect)
        assertTrue("redirects must not be followed blindly", "instanceFollowRedirects = false" in text)
        // G-34: every connection (GET downloads and the proxy POST) is preceded by an allowlist check.
        val connects = Regex("""openConnection\(\)""").findAll(text).count()
        val checks = Regex("""NetworkAllowlist\.isAllowed\(""").findAll(text).count()
        assertTrue("each openConnection needs its own allowlist check", connects in 1..checks)
        val post = text.substringAfter("override fun postJson(")
        assertTrue("POST checks the allowlist first", post.indexOf("NetworkAllowlist.isAllowed(url)") in 0 until post.indexOf("openConnection()"))
        assertTrue("POST never follows redirects", "instanceFollowRedirects = false" in post)
    }

    @Test
    fun cleartextIsOffInTheNetworkSecurityConfig() {
        val config = File(projectRoot, "app/src/main/res/xml/network_security_config.xml").readText()
        assertTrue("""cleartextTrafficPermitted="false"""" in config)
        assertTrue("user-installed CAs must not be trusted", """src="user"""" !in config)
    }
}
