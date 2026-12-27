package com.uphill.app

import com.uphill.app.data.Net
import com.uphill.app.data.Updates
import com.uphill.app.platform.INSTALLER
import com.uphill.app.platform.signedWith
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    private val keys = newKeys()
    private val mine = { text: String, signature: String -> signedWith(keys.shown(), text, signature) }

    private fun newKeys() = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    private fun KeyPair.shown() = Base64.getEncoder().encodeToString(public.encoded)
    private fun KeyPair.sign(text: String) =
        Base64.getEncoder().encodeToString(Signature.getInstance("Ed25519").run { initSign(private); update(text.toByteArray()); sign() })

    private fun files(file: String = INSTALLER, digest: String = "sha256:abc") = JSONArray("""[{"name":"Uphill-Other.zip","digest":"sha256:def"},{"name":"$file","digest":"$digest"}]""")
    private fun release(tag: String, files: JSONArray = files(), signature: String? = keys.sign(Updates.signedText(tag.drop(1), files)), notes: String = "Now with **hats**.\n\n### More") =
        JSONObject().put("tag_name", tag).put("body", notes).put("assets", files).putOpt("signature", signature).toString()

    @Test fun comparesVersionsAsNumbers() {
        assertTrue(Updates.isNewer("1.10.0", "1.9.3"))
        assertTrue(Updates.isNewer("2.0", "1.9.9"))
        assertFalse(Updates.isNewer("1.5.0", "1.5"))
        assertFalse(Updates.isNewer("1.4.0", "1.5.0"))
        assertFalse(Updates.isNewer("1.6.0-beta", "1.5.0"))
    }

    @Test fun offersOnlyANewerReleaseWithAFileForThisSystem() {
        val update = Updates.parse(release("v1.6.0"), "1.5.0", mine)!!
        assertEquals("1.6.0", update.version)
        assertEquals("Now with hats.", update.summary)
        assertTrue(update.url.endsWith("/download/v1.6.0/$INSTALLER"))
        assertEquals("abc", update.sha256)
        assertNull(Updates.parse(release("v1.5.0"), "1.5.0", mine))
        assertNull(Updates.parse(release("v1.6.0", files("notes.txt")), "1.5.0", mine))
        assertNull(Updates.parse("<html>Sign in to this Wi-Fi</html>", "1.5.0", mine))
    }

    /** Someone who got into the repository can change everything but the signature. */
    @Test fun offersNothingThatUphillDidNotSign() {
        val good = keys.sign(Updates.signedText("1.6.0", files()))
        fun offered(json: String) = Updates.parse(json, "1.5.0", mine) != null
        assertTrue(offered(release("v1.6.0", signature = good)))
        assertFalse("no signature", offered(release("v1.6.0", signature = null)))
        assertFalse("not a signature", offered(release("v1.6.0", signature = "abc")))
        assertFalse("another key", offered(release("v1.6.0", signature = newKeys().sign(Updates.signedText("1.6.0", files())))))
        assertFalse("another file", offered(release("v1.6.0", files(digest = "sha256:abd"), good)))
        assertFalse("a higher version", offered(release("v1.6.1", signature = good)))
        assertFalse("one file more", offered(release("v1.6.0", files().put(JSONObject().put("name", INSTALLER).put("digest", "sha256:abd")), good)))
        val swapped = JSONArray().put(JSONObject().put("name", INSTALLER).put("digest", "sha256:abd")).putAll(files())
        assertFalse("one file before it", offered(release("v1.6.0", swapped, good)))
    }

    /** GitHub's API has no place for it, so it is in the notes there, where nobody sees it. */
    @Test fun findsTheSignatureInTheNotes() {
        val good = keys.sign(Updates.signedText("1.6.0", files()))
        val update = Updates.parse(release("v1.6.0", signature = null, notes = "Now with **hats**.\n\n<!-- signature: $good -->"), "1.5.0", mine)!!
        assertEquals("Now with hats.", update.summary)
        assertNull(Updates.parse(release("v1.6.1", signature = null, notes = "Hats.\n\n<!-- signature: $good -->"), "1.5.0", mine))
    }

    /** Version 1.16.1 as it went out, signed with the real key. If this fails, apps could no longer update. */
    @Test fun knowsTheRealKey() {
        val files = JSONArray(
            """[{"name":"Uphill-Android.apk","digest":"sha256:eb370fac46ff877a74aaec29e7e72a65a53eb7802498122180a9538baaef5402"},
            {"name":"Uphill-Windows.exe","digest":"sha256:0ff741dd9e0da518988793c0b2a0cebdb667a03654453c49e63d13c2001a2f63"},
            {"name":"Uphill-Mac-Apple-Silicon.dmg","digest":"sha256:82cb22c902d9d9af9f4e36142c7853248784ed2971c2387d8671c501c4f2f960"},
            {"name":"Uphill-Mac-Intel.dmg","digest":"sha256:1cf98d8b0f0cf06f1a613f444d961ae30a54d77eb6a5fb007e0b7812f340bf84"}]""",
        )
        val real = "nzUFsIRBd+HDxm1xAx3yMsJ1dPXpaGwiIjJ1NaQDnf9zi6d84xQMaT02ocyTqRLBKgB8jk9D4FASHGhie9rkBw=="
        assertEquals("1.16.1", Updates.parse(release("v1.16.1", files, real), "1.16.0")!!.version)
        assertNull(Updates.parse(release("v1.16.2", files, real), "1.16.0"))
        assertNull("the test's own key", Updates.parse(release("v1.16.1", files), "1.16.0"))
    }

    @Test fun summaryIsOnePlainLine() {
        assertEquals("Read more here.", Updates.summary("# Title\n\n| a | b |\n- item\nRead [more](https://x.y) `here`."))
        assertEquals("Bold start.", Updates.summary("**Bold** start."))
        assertEquals("Improvements and fixes.", Updates.summary("### Only headings"))
        assertEquals(118, Updates.summary("a".repeat(300)).length)
    }

    @Test fun retriesSoonThenLessOften() {
        assertEquals(listOf(1L, 2L, 4L, 8L, 16L, 30L, 30L), (0..6).map { Updates.retryDelay(it) / 60_000 })
        assertEquals(30L, Updates.retryDelay(1000) / 60_000)
    }

    @Test fun readsHttpHeadersAndStopsAtTheBody() {
        val answer = "HTTP/1.1 302 Found\r\nLocation: https://a.b/c?d=e:f\r\nContent-Length: 4\r\n\r\nbody".byteInputStream()
        val (code, headers) = Net.head(answer)
        assertEquals(302, code)
        assertEquals("https://a.b/c?d=e:f", headers["location"])
        assertEquals("body", answer.bufferedReader().readText())
        assertTrue(runCatching { Net.head("".byteInputStream()) }.isFailure)
        assertTrue(runCatching { Net.head("nonsense\r\n\r\n".byteInputStream()) }.isFailure)
    }

    /** A server that drops the connection half way, then honours the request for the rest. */
    @Test fun downloadCarriesOnAfterADroppedConnection() {
        val content = ByteArray(300_000) { (it * 7).toByte() }
        val asked = mutableListOf<String?>()
        val server = com.sun.net.httpserver.HttpServer.create(java.net.InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/moved") { it.responseHeaders.add("Location", "/file"); it.sendResponseHeaders(302, -1); it.close() }
        server.createContext("/file") {
            val range = it.requestHeaders.getFirst("Range").also(asked::add)
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            it.sendResponseHeaders(if (range == null) 200 else 206, (content.size - from).toLong())
            val end = if (range == null) 100_000 else content.size
            runCatching { it.responseBody.write(content, from, end - from); it.responseBody.flush() }
            it.close()
        }
        server.start()
        try {
            val file = java.io.File.createTempFile("download", null)
            val seen = mutableListOf<Float>()
            Net.file("http://127.0.0.1:${server.address.port}/moved", file) { seen += it }
            assertTrue(content.contentEquals(file.readBytes()))
            assertTrue("$asked", asked.first() == null && asked.size == 2)
            assertEquals(1f, seen.last())
            assertEquals(seen.sorted(), seen)
            assertEquals(java.security.MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }, Updates.sha256(file))
        } finally {
            server.stop(0)
        }
    }

    /** What tools/update-json.sh writes must be what the app reads. */
    @Test fun readsTheReleaseFile() {
        val notes = java.io.File.createTempFile("notes", ".md").apply { writeText("Now with **hats**.\n\n### More\n") }
        val script = java.io.File("../tools/update-json.sh")
        org.junit.Assume.assumeFalse("needs a Unix shell", System.getProperty("os.name").startsWith("Windows"))
        val files = java.nio.file.Files.createTempDirectory("files").toFile()
        listOf("Uphill-Android.apk", "Uphill-Windows.exe", "Uphill-Mac-Apple-Silicon.dmg", "Uphill-Mac-Intel.dmg").forEach { java.io.File(files, it).writeText(it) }
        val key = java.io.File(files, "keys/test.pem")
        fun run(vararg arguments: String) = ProcessBuilder(listOf(script.path) + arguments).redirectError(ProcessBuilder.Redirect.INHERIT)
            .apply { environment()["UPHILL_UPDATE_KEY"] = key.path }.start().inputStream.bufferedReader().readText()
        val shown = run("key").trim()
        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(java.nio.file.Files.getPosixFilePermissions(key.toPath())))
        assertEquals("a key is never replaced", "", run("key"))
        val json = run("v9.0.0", notes.path, files.path)
        val genuine = { text: String, signature: String -> signedWith(shown, text, signature) }
        assertNull("signed with another key", Updates.parse(json, "1.5.0"))
        // The same through GitHub's API, which adds the notes in full.
        val told = JSONObject(json).put("body", run("notes", "v9.0.0", notes.path, files.path)).apply { remove("signature") }.toString()
        assertEquals("9.0.0", Updates.parse(told, "1.5.0", genuine)!!.version)
        val update = Updates.parse(json, "1.5.0", genuine)!!
        assertEquals(Updates.sha256(java.io.File(files, INSTALLER)), update.sha256)
        assertEquals("9.0.0", update.version)
        assertEquals("Now with hats.", update.summary)
    }
}
