package com.example.core

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Bridge to the 4-crate Rust engine (`librusk_jni.so`).
 * When compiled with the Android NDK (`scripts/build-rust.sh`), calls delegate to Rust.
 * When the native library is absent (e.g., NDK-less build environments), transparently uses
 * equivalent bounded-buffer Kotlin streaming implementations.
 */
object RustCoreBridge {
    private val nativeLoaded: Boolean = try {
        System.loadLibrary("rusk_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    @JvmStatic
    private external fun nativeVersion(): String?

    @JvmStatic
    private external fun nativeFileSha256(path: String): String?

    @JvmStatic
    private external fun nativePartialFingerprint(path: String): String?

    val isNativeActive: Boolean
        get() = nativeLoaded

    fun engineDescription(): String {
        if (nativeLoaded) {
            val ver = runCatching { nativeVersion() }.getOrNull()
            if (!ver.isNullOrBlank()) return "Rust Native ($ver)"
        }
        return "Kotlin Engine (NDK native bridge ready)"
    }

    fun adaptiveBufferSize(totalBytes: Long): Int =
        if (totalBytes >= 64L * 1024L * 1024L) 256 * 1024 else 64 * 1024

    fun fileSha256(file: File): String {
        if (nativeLoaded) {
            val nativeDigest = runCatching { nativeFileSha256(file.absolutePath) }.getOrNull()
            if (!nativeDigest.isNullOrBlank()) return nativeDigest
        }
        FileInputStream(file).use { return streamSha256(it) }
    }

    fun streamSha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Computes a fast fingerprint from file size + head 64 KiB + tail 64 KiB. */
    fun partialFingerprint(file: File): String {
        if (nativeLoaded) {
            val nativeFp = runCatching { nativePartialFingerprint(file.absolutePath) }.getOrNull()
            if (!nativeFp.isNullOrBlank()) return nativeFp
        }
        val sampleSize = 64 * 1024
        val digest = MessageDigest.getInstance("SHA-256")
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            digest.update(len.toString().toByteArray(Charsets.UTF_8))
            val buf = ByteArray(sampleSize)
            val head = raf.read(buf)
            if (head > 0) digest.update(buf, 0, head)
            if (len > sampleSize) {
                raf.seek(len - sampleSize)
                val tail = raf.read(buf)
                if (tail > 0) digest.update(buf, 0, tail)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
