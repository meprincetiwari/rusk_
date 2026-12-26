package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.platform.RuskDocumentsProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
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

}
