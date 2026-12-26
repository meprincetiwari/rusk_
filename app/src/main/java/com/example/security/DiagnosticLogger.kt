package com.example.security

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * Redacted local-only diagnostic logger. Never transmits logs over the network and
 * strips credentials, private keys, and authorization headers before recording.
 */
object DiagnosticLogger {
    private const val MAX_MEMORY_ENTRIES = 250
    private const val MAX_FILE_BYTES = 512 * 1024

    private val entries = ConcurrentLinkedDeque<String>()
    private var logFile: File? = null
    @Volatile
    var enabled: Boolean = true

    private val redactPatterns = listOf(
        Regex("(?i)Authorization\\s*:\\s*\\S+\\s+\\S+"),
        Regex("(?i)Bearer\\s+\\S+"),
        Regex("(?i)Basic\\s+[A-Za-z0-9+/=]+"),
        Regex("(?i)(password|passphrase|secret|token|authorization|private[_-]?key)\\s*[:=]\\s*\\S+")
    )

    fun init(context: Context) {
        val dir = File(context.filesDir, "diagnostics").apply { mkdirs() }
        logFile = File(dir, "rusk.log")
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
        if (!enabled) return
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "$timestamp [$level/$tag] ${redact(message)}"
        entries.addLast(line)
        while (entries.size > MAX_MEMORY_ENTRIES) {
            entries.pollFirst()
        }
        val file = logFile ?: return
        runCatching {
            if (file.exists() && file.length() > MAX_FILE_BYTES) {
                file.writeText(entries.joinToString("\n") + "\n")
            } else {
                file.appendText(line + "\n")
            }
        }
    }

    fun readRecent(): List<String> = entries.toList().asReversed()

    fun clear() {
        entries.clear()
        runCatching { logFile?.delete() }
    }
}
