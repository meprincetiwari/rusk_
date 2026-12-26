package com.example.security

import android.content.Context
import java.io.File

/**
 * Redacted local-only diagnostic logger. Never transmits logs over the network and
 * strips credentials, private keys, and authorization headers before recording.
 */
object DiagnosticLogger {
    private val redactPatterns = listOf(
        Regex("(?i)Authorization\\s*:\\s*\\S+\\s+\\S+"),
        Regex("(?i)Bearer\\s+\\S+"),
        Regex("(?i)Basic\\s+[A-Za-z0-9+/=]+"),
        Regex("(?i)(password|passphrase|secret|token|authorization|private[_-]?key)\\s*[:=]\\s*\\S+")
    )

    fun init(context: Context) {
        // Delete only the old application-owned diagnostic file. No user files touched.
        runCatching { File(context.filesDir, "diagnostics/rusk.log").delete() }
    }

    fun info(tag: String, message: String) = write("I", tag, message)
    fun warn(tag: String, message: String) = write("W", tag, message)
    fun error(tag: String, message: String) = write("E", tag, message)

    fun redact(raw: String): String {
        var sanitized = raw
        for (pattern in redactPatterns) {
            sanitized = pattern.replace(sanitized) { match ->
                val prefix = match.value.substringBefore(':').substringBefore('=').substringBefore(' ')
                "$prefix=[REDACTED]"
            }
        }
        return sanitized
    }

    private fun write(level: String, tag: String, message: String) {
        if (com.example.BuildConfig.DEBUG) android.util.Log.d("rusk.diagnostic", "$level/$tag")
    }
}
