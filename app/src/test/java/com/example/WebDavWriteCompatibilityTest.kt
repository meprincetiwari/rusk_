package com.example

import com.example.core.AuthMethod
import com.example.core.StorageError
import com.example.core.StorageResult
import com.example.network.WebDavStorageProvider
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

class WebDavWriteCompatibilityTest {
    private suspend fun withProvider(
        handler: (HttpExchange) -> Unit,
        block: suspend (WebDavStorageProvider) -> Unit
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            try { handler(exchange) } finally { exchange.close() }
        }
        server.start()
        val provider = WebDavStorageProvider(
            providerId = "test", displayName = "Test", host = "127.0.0.1",
            port = server.address.port, useTls = false, rootPath = "/",
            authMethod = AuthMethod.PASSWORD, username = "demo", password = "demo",
            timeoutSeconds = 3
        )
        try { block(provider) } finally {
            provider.close()
            server.stop(0)
        }
    }

    @Test(timeout = 15000)
    fun forbiddenHeadFallsBackToDavAndMissingIsNotAnError() = runBlocking {
        val methods = CopyOnWriteArrayList<String>()
        withProvider({ e ->
            methods.add(e.requestMethod)
            e.requestBody.use { it.readBytes() }
            e.sendResponseHeaders(if (e.requestMethod == "HEAD") 403 else 404, -1)
        }) { provider ->
            assertEquals(StorageResult.Success(false), provider.exists("webdav://test/new.txt"))
            assertEquals(listOf("HEAD", "PROPFIND"), methods.toList())
        }
    }

    @Test(timeout = 15000)
    fun forbiddenDavIsNotTreatedAsMissing() = runBlocking {
        withProvider({ e ->
            e.requestBody.use { it.readBytes() }
            e.sendResponseHeaders(403, -1)
        }) { provider ->
            val error = provider.exists("webdav://test/new.txt").errorOrNull()
            assertTrue(error is StorageError.PermissionDenied)
            assertTrue(error!!.message.contains("PROPFIND"))
        }
    }

    @Test(timeout = 15000)
    fun successfulPutPreservesPayload() = runBlocking {
        val expected = "rusk upload test".toByteArray()
        val received = CopyOnWriteArrayList<Byte>()
        withProvider({ e ->
            assertEquals("PUT", e.requestMethod)
            received.addAll(e.requestBody.use { it.readBytes() }.toList())
            e.sendResponseHeaders(201, -1)
        }) { provider ->
            val output = provider.openWrite("webdav://test/new.txt", expected.size.toLong(), 0).getOrNull()!!
            output.use { it.write(expected) }
            assertArrayEquals(expected, received.toByteArray())
        }
    }

    @Test(timeout = 15000)
    fun forbiddenPutPreservesHttpStatus() = runBlocking {
        withProvider({ e ->
            e.requestBody.use { it.readBytes() }
            e.sendResponseHeaders(403, -1)
        }) { provider ->
            val output = provider.openWrite("webdav://test/new.txt", 1, 0).getOrNull()!!
            val error = runCatching { output.use { it.write(7) } }.exceptionOrNull()
            assertTrue(error is IOException)
            assertTrue(error!!.message.orEmpty().contains("PUT forbidden (HTTP 403)"))
        }
    }

    @Test(timeout = 15000)
    fun redirectedPutIsNotReplayedAsGet() = runBlocking {
        val methods = CopyOnWriteArrayList<String>()
        withProvider({ e ->
            methods.add(e.requestMethod)
            e.requestBody.use { it.readBytes() }
            e.responseHeaders.add("Location", "/redirected")
            e.sendResponseHeaders(302, -1)
        }) { provider ->
            val output = provider.openWrite("webdav://test/new.txt", 1, 0).getOrNull()!!
            val error = runCatching { output.use { it.write(7) } }.exceptionOrNull()
            assertTrue(error!!.message.orEmpty().contains("PUT redirected (HTTP 302)"))
            assertEquals(listOf("PUT"), methods.toList())
        }
    }

    @Test(timeout = 15000)
    fun forbiddenMoveIsReportedSeparately() = runBlocking {
        val headers = CopyOnWriteArrayList<String>()
        withProvider({ e ->
            assertEquals("MOVE", e.requestMethod)
            headers.add(e.requestHeaders.getFirst("Overwrite"))
            headers.add(e.requestHeaders.getFirst("Destination"))
            e.sendResponseHeaders(403, -1)
        }) { provider ->
            val error = provider.rename("webdav://test/staged.tmp", "new file.txt").errorOrNull()
            assertTrue(error is StorageError.PermissionDenied)
            assertTrue(error!!.message.contains("MOVE forbidden (HTTP 403)"))
            assertEquals("F", headers[0])
            assertTrue(headers[1].endsWith("/new%20file.txt"))
        }
    }
}
