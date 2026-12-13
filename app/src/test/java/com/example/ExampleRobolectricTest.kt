package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name and english strings from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals("VYROX VPN", context.getString(R.string.app_name))
    assertEquals("Home", context.getString(R.string.nav_home))
    assertEquals("Servers", context.getString(R.string.nav_servers))
    assertEquals("Connected", context.getString(R.string.state_connected))
  }
}
