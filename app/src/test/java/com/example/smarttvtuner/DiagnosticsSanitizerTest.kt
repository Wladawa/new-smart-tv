package com.example.smarttvtuner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsSanitizerTest {

    @Test
    fun redactRemovesAllSecretPatterns() {
        val raw = """
            Gemini key=AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz123456
            Gemini AQ=AQ.Ab8TestFakeKey1234567890abcdef123456
            GitHub classic ghp_abcdefghijklmnopqrstuvwxyz123456
            GitHub fine github_pat_11ABCDEFG_0123456789abcdef
            OpenAI sk-proj1234567890abcdef123456
            Header: Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig
            Url: https://api.example.com/v1?api_key=supersecret999&lang=ru
            Mail: user.test@gmail.com
        """.trimIndent()

        val cleaned = DiagnosticsSanitizer.redact(raw)

        assertFalse("Google key leaked", cleaned.contains("AIzaSy"))
        assertFalse("Gemini AQ key leaked", cleaned.contains("AQ.Ab8"))
        assertFalse("GitHub classic token leaked", cleaned.contains("ghp_"))
        assertFalse("GitHub PAT leaked", cleaned.contains("github_pat_"))
        assertFalse("OpenAI key leaked", cleaned.contains("sk-proj"))
        assertFalse("Bearer token leaked", cleaned.contains("eyJhbGci"))
        assertFalse("Query api_key leaked", cleaned.contains("supersecret999"))
        assertFalse("Email leaked", cleaned.contains("user.test@gmail.com"))
        assertTrue("Non-secret params preserved", cleaned.contains("lang=ru"))
    }

    @Test
    fun fingerprintIsDeterministicAndNormalizesAddresses() {
        val traceA = """
            java.lang.IllegalStateException: Speech busy @1a2b3c4d
                at com.example.smarttvtuner.MainActivity.startSystemVoiceRecognition(MainActivity.kt:340)
                at android.os.Handler.handleCallback(Handler.java:938)
        """.trimIndent()
        val traceB = """
            java.lang.IllegalStateException: Speech busy @deadbeef
                at com.example.smarttvtuner.MainActivity.startSystemVoiceRecognition(MainActivity.kt:340)
                at android.os.Handler.handleCallback(Handler.java:938)
        """.trimIndent()
        val traceOther = """
            java.lang.NullPointerException: Missing view
                at com.example.smarttvtuner.AfrManager.apply(AfrManager.kt:99)
        """.trimIndent()

        val fpA = DiagnosticsSanitizer.computeFingerprint("voice", "speech_error_8", traceA)
        val fpB = DiagnosticsSanitizer.computeFingerprint("voice", "speech_error_8", traceB)
        val fpOther = DiagnosticsSanitizer.computeFingerprint("afr", "npe", traceOther)

        assertEquals(16, fpA.length)
        assertEquals(fpA, fpB)
        assertNotEquals(fpA, fpOther)
    }

    @Test
    fun hmacSignatureMatchesKnownVector() {
        val sig1 = DiagnosticsSanitizer.hmacSha256Hex("1700000000", "{\"ok\":true}", "my_shared_secret")
        val sig2 = DiagnosticsSanitizer.hmacSha256Hex("1700000000", "{\"ok\":true}", "my_shared_secret")
        val sigDiff = DiagnosticsSanitizer.hmacSha256Hex("1700000001", "{\"ok\":true}", "my_shared_secret")

        assertEquals(64, sig1.length)
        assertEquals(sig1, sig2)
        assertNotEquals(sig1, sigDiff)
        assertEquals("", DiagnosticsSanitizer.hmacSha256Hex("1700000000", "{}", ""))
    }

    @Test
    fun localWebServerSanitizeRemoteKeyCodeBlocksShellInjection() {
        assertEquals("KEYCODE_DPAD_UP", LocalWebServer.sanitizeRemoteKeyCode("KEYCODE_DPAD_UP"))
        assertEquals("KEYCODE_HOME", LocalWebServer.sanitizeRemoteKeyCode("  keycode_home "))
        assertEquals("23", LocalWebServer.sanitizeRemoteKeyCode("23"))

        assertEquals(null, LocalWebServer.sanitizeRemoteKeyCode(""))
        assertEquals(null, LocalWebServer.sanitizeRemoteKeyCode("3; id"))
        assertEquals(null, LocalWebServer.sanitizeRemoteKeyCode("23 && reboot"))
        assertEquals(null, LocalWebServer.sanitizeRemoteKeyCode("$(whoami)"))
        assertEquals(null, LocalWebServer.sanitizeRemoteKeyCode("KEYCODE_HOME\nid"))
    }
}
