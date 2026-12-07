package com.google.android.accessibility.talkback

import android.content.Context
import com.google.android.accessibility.utils.SharedPreferencesUtils
import java.lang.reflect.InvocationTargetException
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * AUDIT-ONLY smoke test (not part of the shipped suite): drives the real
 * onServiceConnected() startup path under Robolectric, once as a fresh install
 * and once seeded the way a 2.1 -> 2.2 upgrade on a real device would look
 * (app_version=11, VoiceOver preset recorded, lift-to-type stored), and prints
 * any throwable with its full stack so the failing frame is visible.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HaroldStartupSmokeTest {

  private fun callOnServiceConnected(service: TalkBackService) {
    val m = TalkBackService::class.java.getDeclaredMethod("onServiceConnected")
    m.isAccessible = true
    try {
      m.invoke(service)
    } catch (e: InvocationTargetException) {
      val cause = e.targetException ?: e
      println("SMOKE_CRASH_BEGIN")
      cause.printStackTrace()
      println("SMOKE_CRASH_END")
      throw AssertionError("onServiceConnected threw", cause)
    }
  }

  @Test
  fun freshInstallStart() {
    val service = Robolectric.buildService(TalkBackService::class.java).create().get()
    callOnServiceConnected(service)
    println("SMOKE_OK freshInstall")
  }

  @Test
  fun upgradeFrom21Start() {
    val app = RuntimeEnvironment.getApplication()
    val prefs = SharedPreferencesUtils.getSharedPreferences(app as Context)
    prefs
      .edit()
      .putInt("app_version", 11)
      .putString("pref_harold_gesture_preset_key", "voiceover")
      .putString("pref_typing_confirmation", "1")
      .commit()
    val service = Robolectric.buildService(TalkBackService::class.java).create().get()
    callOnServiceConnected(service)
    println("SMOKE_OK upgradeFrom21")
  }
}
