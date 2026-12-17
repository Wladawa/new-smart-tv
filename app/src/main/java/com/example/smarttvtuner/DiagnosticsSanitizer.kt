package com.example.smarttvtuner

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Чистые утилиты для безопасной санитизации логов, вычисления детерминированного fingerprint
 * и HMAC-SHA256 подписи запросов телеметрии. Без Android-зависимостей — покрывается JVM unit-тестами.
 */
object DiagnosticsSanitizer {

    private val REDACTION_PATTERNS: List<Pair<Regex, String>> = listOf(
        // Google / Gemini API keys (including newer AQ.* tokens)
        Regex("AIza[0-9A-Za-z_\\-]{20,}") to "[REDACTED_GOOGLE_KEY]",
        Regex("AQ\\.[0-9A-Za-z_\\-]{20,}") to "[REDACTED_GOOGLE_KEY]",
        // GitHub Classic & Fine-Grained PATs
        Regex("gh[pousr]_[0-9A-Za-z_]{20,}") to "[REDACTED_GH_TOKEN]",
        Regex("github_pat_[0-9A-Za-z_]{20,}") to "[REDACTED_GH_PAT]",
        // OpenAI / Groq / generic sk- keys
        Regex("sk-[0-9A-Za-z_\\-]{16,}") to "[REDACTED_API_KEY]",
        // Bearer tokens & Authorization headers
        Regex("(?i)(Bearer\\s+)[0-9A-Za-z._\\-]{12,}") to "$1[REDACTED_TOKEN]",
        // Query parameters containing secrets (?key=..., &api_key=..., &token=...)
        Regex("(?i)([?&](?:key|api_key|apikey|token|secret|password|auth)=)[^&\\s\"']+") to "$1[REDACTED]",
        // Email addresses
        Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}") to "[REDACTED_EMAIL]"
    )

    /**
     * Удаляет потенциальные API-ключи, токены и email из текста/стектрейса перед отправкой в облако.
     */
    fun redact(raw: String, maxChars: Int = 12_000): String {
        if (raw.isEmpty()) return ""
        var result = raw
        for ((pattern, replacement) in REDACTION_PATTERNS) {
            result = pattern.replace(result, replacement)
        }
        return if (result.length > maxChars) {
            result.take(maxChars) + "\n...[truncated]"
        } else {
            result
        }
    }

    /**
     * Вычисляет стабильный 16-символьный hex fingerprint для дедупликации одинаковых сбоев
     * на ТВ и в GitHub Issues (игнорирует меняющиеся адреса памяти и номера потоков).
     */
    fun computeFingerprint(
        category: String,
        code: String,
        stackTraceOrMessage: String
    ): String {
        val topFrame = stackTraceOrMessage
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("at com.example.smarttvtuner.") }
            ?: stackTraceOrMessage
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("at ") || it.contains("Exception") || it.contains("Error") }
            ?: stackTraceOrMessage.take(120)

        val normalizedFrame = topFrame
            .replace(Regex("@[0-9a-fA-F]+"), "@HEX")
            .replace(Regex("\\b\\d{4,}\\b"), "NUM")
            .trim()

        val canonical = "${category.trim().lowercase()}|${code.trim().lowercase()}|$normalizedFrame"
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /**
     * Подпись HMAC-SHA256(timestamp + "." + body, secret) в hex для защиты Cloudflare Worker от спама.
     */
    fun hmacSha256Hex(timestampSec: String, body: String, secret: String): String {
        if (secret.isBlank()) return ""
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val payload = "$timestampSec.$body".toByteArray(Charsets.UTF_8)
        return mac.doFinal(payload).joinToString("") { "%02x".format(it) }
    }
}
