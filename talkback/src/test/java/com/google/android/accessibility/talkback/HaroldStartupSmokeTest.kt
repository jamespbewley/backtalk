package com.google.android.accessibility.talkback

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import com.google.android.accessibility.talkback.migration.MigrationFiles
import com.google.android.accessibility.utils.FormFactorUtils
import com.google.android.accessibility.utils.SharedPreferencesUtils
import java.lang.reflect.InvocationTargetException
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Startup smoke test: drives the real onServiceConnected() startup path under Robolectric, once
 * as a fresh install and once seeded the way a 2.1 -> 2.2 upgrade on a real device would look
 * (app_version=11, VoiceOver preset recorded, lift-to-type stored), plus a third test that seeds
 * the app-ID migration state and drives the real Application.onCreate(). Any throwable is
 * printed with its full stack so the failing frame is visible.
 *
 * FIDELITY (B15): the shipped APK declares TalkBackApplication in its merged manifest (root
 * src/main/AndroidManifest.xml), so on a real device Application.onCreate() runs before any
 * service starts. The :talkback test manifest does NOT carry that declaration, so Robolectric
 * creates a plain Application and onCreate never ran — the first version of this test therefore
 * failed on healthy code with "We need to initialize FormFactorUtils before checking the type
 * of form factor." (CI run #294). These tests create the real Application explicitly, so a
 * failure here names a real startup bug, not the test harness.
 *
 * NOTE (B15-fix): the first corrected version used RuntimeEnvironment.setProcessName() and
 * Robolectric.buildApplication(), neither of which resolves against this repo's Robolectric
 * (CI run #296 failed at compilePhoneDebugUnitTestKotlin on both). The Application is instead
 * instantiated directly and attached to the Robolectric application's base context via
 * reflection, which is all onCreate() needs — every context call routes through the base.
 * NOTE (B15-fix2, CI run #298): the attach lookup must use ContextWrapper, where
 * attachBaseContext is declared — getDeclaredMethod on Application.class throws
 * NoSuchMethodException because the method lives in the superclass.
 * The process-name pinning was dropped too; the migrationStateStart attempts assertion
 * catches a vacuous pass if the main-process gate ever returns early.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HaroldStartupSmokeTest {

  /** Runs the real Application.onCreate() the way the system does on a real device. */
  private fun startApplication(): TalkBackApplication {
    val app = TalkBackApplication()
    // attachBaseContext is declared in ContextWrapper (Application's superclass), not in
    // Application itself — getDeclaredMethod on Application.class throws
    // NoSuchMethodException (CI run #298). Look it up on ContextWrapper.
    val attach =
      ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", Context::class.java)
    attach.isAccessible = true
    attach.invoke(app, RuntimeEnvironment.getApplication())
    app.onCreate()
    return app
  }

  /** Starts the service the way the system does, after the Application has run. */
  private fun startService(): TalkBackService {
    startApplication()
    val service = Robolectric.buildService(TalkBackService::class.java).create().get()
    callOnServiceConnected(service)
    return service
  }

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
    startService()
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
    startService()
    println("SMOKE_OK upgradeFrom21")
  }

  /**
   * Seeds the app-ID migration state the way a 2.1 -> 2.2 upgrade leaves it (import not yet
   * done, old version recorded), then drives the real Application.onCreate() and asserts it
   * survives. This is the path the B15 guard on SettingsImporter.importIfNeeded() protects:
   * the import runs before FormFactorUtils.initialize(), so a throw there used to kill the
   * whole process before the form-factor singleton existed.
   *
   * The attempts assertion is load-bearing: it proves the import actually ran past its
   * early-return gates (main process, user unlocked, not done) instead of the test passing
   * vacuously. With no old app installed the import short-circuits to done=true after one
   * attempt, which is the expected outcome here — the full cross-app copy cannot run under
   * Robolectric (no old app, no content provider to query).
   */
  @Test
  fun migrationStateStart() {
    val app = RuntimeEnvironment.getApplication()
    val state =
      SharedPreferencesUtils.getSharedPreferences(app as Context, MigrationFiles.STATE_PREFS)
    state.edit().putBoolean("migration_done", false).putInt("migration_attempts", 0).commit()
    val prefs = SharedPreferencesUtils.getSharedPreferences(app as Context)
    prefs.edit().putInt("app_version", 11).commit()

    startApplication()

    assertTrue(
      "SettingsImporter.importIfNeeded did not run (early return); the test is vacuous",
      state.getInt("migration_attempts", 0) >= 1)
    // The form-factor singleton must be up after Application.onCreate() — this is the call
    // that threw IllegalStateException in CI run #294 when onCreate never ran.
    FormFactorUtils.isAndroidWear()

    val service = Robolectric.buildService(TalkBackService::class.java).create().get()
    callOnServiceConnected(service)
    println("SMOKE_OK migrationState")
  }
}
