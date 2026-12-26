package com.example

import com.example.core.PathUtils
import com.example.core.RustCoreBridge
import com.example.core.StorageResult
import com.example.core.TransferStatus
import com.example.platform.RuskDocumentsProvider
import com.example.security.DiagnosticLogger
import com.example.tools.ArchiveEngine
import com.example.tools.StorageAnalyzer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RuskCoreUnitTest {
    @get:Rule
    val tempDir = TemporaryFolder()

    @Test
    fun pathConfinement_blocksTraversalAndAllowsNested() {
        val base = tempDir.newFolder("extract")
        val ok = PathUtils.resolveConfined(base, "docs/notes.txt")
        assertTrue(ok.canonicalPath.startsWith(base.canonicalPath + File.separator))

        val cases = listOf("../escape.txt", "sub/../../escape.txt", "/etc/passwd", "a\\..\\..\\b")
        for (bad in cases) {
            var threw = false
            try {
                PathUtils.resolveConfined(base, bad)
            } catch (_: SecurityException) {
                threw = true
            }
            assertTrue("Expected SecurityException for '$bad'", threw)
        }
    }

    @Test
    fun keepBothName_avoidsCollisions() {
        val existing = setOf("report.pdf", "report (1).pdf")
        assertEquals("report (2).pdf", PathUtils.generateKeepBothName("report.pdf") { it in existing })
        assertEquals("fresh.txt", PathUtils.generateKeepBothName("fresh.txt") { it in existing })
    }

    @Test
    fun remotePathHelpers_normalizeCorrectly() {
        assertEquals("/a/b", PathUtils.normalizeRemotePath("/a/c/../b/"))
        assertEquals("/", PathUtils.normalizeRemotePath("/../../"))
        assertEquals("/a", PathUtils.parentOfRemotePath("/a/b"))
        assertNull(PathUtils.parentOfRemotePath("/"))
        assertEquals("/a/b/c.txt", PathUtils.joinRemotePath("/a/b", "c.txt"))
    }

    @Test
    fun sha256_matchesKnownVector() {
        val digest = RustCoreBridge.streamSha256("rusk".byteInputStream())
        assertEquals(
            "0d2219c3617d79af7d844e882fa0453a86351458b03789c2c322a88132449076",
            digest
        )
    }

    @Test
    fun diagnosticLogger_redactsSecrets() {
        val raw = "login failed password=supersecret Authorization: Bearer abc.def.ghi Basic dXNlcjpwYXNz"
        val clean = DiagnosticLogger.redact(raw)
        assertFalse(clean.contains("supersecret"))
        assertFalse(clean.contains("abc.def.ghi"))
        assertFalse(clean.contains("dXNlcjpwYXNz"))
    }

    @Test
    fun documentsProvider_roundTripsStableDocId() {
        val encoded = RuskDocumentsProvider.encodeDocId("conn-42", "/Media/video.mp4")
        val decoded = RuskDocumentsProvider.decodeDocId(encoded)
        assertNotNull(decoded)
        assertEquals("conn-42", decoded?.first)
        assertEquals("/Media/video.mp4", decoded?.second)
        assertNull(RuskDocumentsProvider.decodeDocId("not-valid-base64!!!"))
    }

    @Test
    fun duplicateDetection_confirmsOnlyExactContent() {
        val dir = tempDir.newFolder("dups")
        val payloadA = ByteArray(2048) { (it % 251).toByte() }
        val payloadB = payloadA.copyOf().also { it[1024] = (it[1024] + 1).toByte() }

        val f1 = File(dir, "a1.bin").apply { writeBytes(payloadA) }
        val f2 = File(dir, "a2.bin").apply { writeBytes(payloadA) }
        val f3 = File(dir, "b.bin").apply { writeBytes(payloadB) }

        val groups = StorageAnalyzer.detectDuplicatesFromFiles(listOf(f1, f2, f3))
        assertEquals(1, groups.size)
        assertEquals(2, groups.first().files.size)
        assertEquals(2048L, groups.first().reclaimableBytes)
    }

    @Test
    fun archiveEngine_blocksZipSlipAttack() = runTest {
        val dir = tempDir.newFolder("zip_test")
        val maliciousZip = File(dir, "evil.zip")
        ZipOutputStream(FileOutputStream(maliciousZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../escaped.txt"))
            zos.write("pwned".toByteArray())
            zos.closeEntry()
        }
        val extractDir = File(dir, "out")
        val result = ArchiveEngine.extract(maliciousZip, extractDir)
        assertTrue("Expected ZIP Slip extraction to fail", result is StorageResult.Failure)
        assertFalse(File(dir, "escaped.txt").exists())
    }

    @Test
    fun transferStatus_containsAllTenRequiredStates() {
        val names = TransferStatus.entries.map { it.name }.toSet()
        val expected = setOf(
            "QUEUED", "CONNECTING", "RUNNING", "PAUSED", "RECONNECTING",
            "VERIFYING", "COMPLETED", "FAILED", "CANCELLED", "INTERRUPTED"
        )
        assertEquals(expected, names)
    }
}
