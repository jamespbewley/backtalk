package com.google.android.accessibility.talkback

import android.content.Context
import com.google.android.accessibility.talkback.migration.MigrationFiles
import com.google.android.accessibility.utils.FormFactorUtils
import com.google.android.accessibility.utils.SharedPreferencesUtils
import java.lang.reflect.InvocationTargetException
import org.junit.Assert.assertTrue
import org.junit.Before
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
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HaroldStartupSmokeTest {

  @Before
  fun setUp() {
    // SettingsImporter.isMainProcess() compares Application.getProcessName() with the
    // package name. Pin the process name so the migration path actually runs in these
    // tests instead of returning early on a harness default.
    RuntimeEnvironment.setProcessName(RuntimeEnvironment.getApplication().packageName)
  }

  /** Runs the real Application.onCreate() the way the system does on a real device. */
  private fun startApplication(): TalkBackApplication {
    return Robolectric.buildApplication(TalkBackApplication::class.java).create().get()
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
