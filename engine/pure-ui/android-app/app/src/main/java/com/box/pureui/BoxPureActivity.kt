package com.box.pureui

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.WindowManager

/**
 * Standalone side-by-side preview Activity for `Box Pure` (`com.box.pureui`).
 *
 * Uses zero Jetpack Compose dependencies: locks onto the display's highest
 * refresh rate (120 Hz on supported Android 15+ devices) and hands full
 * rendering and touch physics directly to `libbox_pure_ui.so`.
 */
class BoxPureActivity : Activity() {

  private lateinit var surfaceHost: BoxPureSurfaceHost

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      window.isNavigationBarContrastEnforced = false
    }
    requestHighestRefreshRate()

    surfaceHost = BoxPureSurfaceHost(this)
    setContentView(surfaceHost)
  }

  @Deprecated("Uses Activity back hook to stay zero-AndroidX / zero-Compose")
  override fun onBackPressed() {
    if (!surfaceHost.handleBackPress()) {
      @Suppress("DEPRECATION")
      super.onBackPressed()
    }
  }

  private fun requestHighestRefreshRate() {
    runCatching {
      val currentDisplay = display ?: return
      val currentMode = currentDisplay.mode
      val bestMode =
        currentDisplay.supportedModes
          .filter {
            it.physicalWidth == currentMode.physicalWidth &&
              it.physicalHeight == currentMode.physicalHeight
          }
          .maxByOrNull { it.refreshRate } ?: return
      if (bestMode.modeId != currentMode.modeId) {
        val attrs = window.attributes
        attrs.preferredDisplayModeId = bestMode.modeId
        window.attributes = attrs
      }
    }
  }
}
