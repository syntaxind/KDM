package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read localized strings for English and Indonesian`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("Katalis DM", context.getString(R.string.app_name))

    val enConfig = Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) }
    val enContext = context.createConfigurationContext(enConfig)
    assertEquals("All", enContext.getString(R.string.tab_all))

    val idConfig = Configuration(context.resources.configuration).apply { setLocale(Locale.forLanguageTag("in")) }
    val idContext = context.createConfigurationContext(idConfig)
    assertEquals("Semua", idContext.getString(R.string.tab_all))
    assertEquals("Aktif", idContext.getString(R.string.tab_active))
    assertEquals("Selesai", idContext.getString(R.string.tab_completed))
    assertEquals("Gagal", idContext.getString(R.string.tab_failed))
  }
}
