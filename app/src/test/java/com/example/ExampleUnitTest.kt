package com.example

import com.example.model.FreeFireEdition
import com.example.nativebridge.NativeTelemetryBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExampleUnitTest {

  @Test
  fun freeFireEditions_containAllThreeTargets() {
    val pkgs = FreeFireEdition.entries.map { it.packageName }.toSet()
    assertEquals(3, pkgs.size)
    assertTrue("com.dts.freefireth" in pkgs)
    assertTrue("com.dts.freefiremax" in pkgs)
    assertTrue("com.garena.ffvn" in pkgs)
  }

  @Test
  fun gpuFillSavings_scalesQuadraticallyWithResolution() {
    val savingsAtHalf = NativeTelemetryBridge.computeGpuFillSavings(0.5f, 1080, 2388)
    assertEquals(75.0, savingsAtHalf, 0.5)

    val savingsAt65 = NativeTelemetryBridge.computeGpuFillSavings(0.65f, 1080, 2388)
    assertEquals(57.75, savingsAt65, 0.5)
  }

  @Test
  fun bundledVivoProfiles_areValidAndComplete() {
    val candidates = listOf(
      File("src/main/assets/device_profiles.json"),
      File("app/src/main/assets/device_profiles.json")
    )
    val profilesFile = candidates.firstOrNull { it.exists() }
    assertTrue("device_profiles.json must exist", profilesFile != null)

    val raw = profilesFile!!.readText()
    assertTrue("\"vivo_y17s\"" in raw)
    assertTrue("\"vivo_y36_4g\"" in raw)
    assertTrue("\"vivo_y36_5g\"" in raw)
    assertTrue("\"MediaTek Helio G85 (12nm)\"" in raw)
    assertTrue("\"Qualcomm Snapdragon 680 (6nm)\"" in raw)
    assertTrue("\"MediaTek Dimensity 6020 (7nm)\"" in raw)
  }
}
