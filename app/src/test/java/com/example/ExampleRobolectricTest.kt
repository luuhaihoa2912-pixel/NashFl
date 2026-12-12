package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.DeviceProfileRepository
import com.example.model.FreeFireEdition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `app name matches NASH FLAG`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("NASH FLAG", appName)
  }

  @Test
  fun `loads Vivo Y17s and Vivo Y36 profiles and Free Fire targets`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = DeviceProfileRepository(context)
    val profiles = repo.loadProfiles()
    val ids = profiles.map { it.id }.toSet()

    assertTrue(ids.contains("vivo_y17s"))
    assertTrue(ids.contains("vivo_y36_4g"))
    assertTrue(ids.contains("vivo_y36_5g"))

    val pkgs = FreeFireEdition.entries.map { it.packageName }.toSet()
    assertTrue(pkgs.contains("com.dts.freefireth"))
    assertTrue(pkgs.contains("com.dts.freefiremax"))
    assertTrue(pkgs.contains("com.garena.ffvn"))
  }
}
