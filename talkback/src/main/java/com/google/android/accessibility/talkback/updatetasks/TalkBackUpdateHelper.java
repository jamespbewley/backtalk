/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */

package com.google.android.accessibility.talkback.updatetasks;

import static com.google.android.accessibility.talkback.NotificationActivity.HELP_WEB_URL;
import static com.google.android.accessibility.talkback.TalkBackService.PREF_HAS_ONBOARDING_FINISHED;
import static com.google.android.accessibility.talkback.TalkBackService.PREF_HAS_TRAINING_FINISHED;
import static com.google.android.accessibility.talkback.permission.PermissionRequestActivity.PERMISSIONS;
import static com.google.android.accessibility.talkback.preference.PreferencesActivityUtils.GESTURE_CHANGE_NOTIFICATION_ID;
import static com.google.android.accessibility.talkback.preference.TalkBackPreferenceFilter.DISABLE_FREQUENT_UPDATE_UI;
import static com.google.android.accessibility.utils.PackageManagerUtils.TALKBACK_PACKAGE;
import static java.util.Arrays.stream;

import android.Manifest.permission;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.content.res.Resources;
import android.os.Handler;
import android.text.TextUtils;
import androidx.annotation.Nullable;
import com.google.android.accessibility.talkback.NotificationActivity;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.TalkBackService;
import com.google.android.accessibility.talkback.actor.FullScreenReadDialog;
import com.google.android.accessibility.talkback.eventprocessor.PhoneticLetterMode;
import com.google.android.accessibility.talkback.focusmanagement.FocusProcessorForTapAndTouchExploration;
import com.google.android.accessibility.talkback.gesture.GesturePresetManager;
import com.google.android.accessibility.talkback.keyboard.DefaultKeyComboModel;
import com.google.android.accessibility.talkback.keyboard.KeyComboManager;
import com.google.android.accessibility.talkback.keyboard.NewKeyComboModel;
import com.google.android.accessibility.talkback.preference.GestureChangeNotificationActivity;
import com.google.android.accessibility.talkback.preference.PreferencesActivityUtils;
import com.google.android.accessibility.talkback.selector.SelectorController;
import com.google.android.accessibility.talkback.utils.NotificationUtils;
import com.google.android.accessibility.talkback.utils.TalkBackSharedPreferencesUtils;
import com.google.android.accessibility.talkback.utils.VerbosityPreferences;
import com.google.android.accessibility.utils.AccessibilityEventUtils;
import com.google.android.accessibility.utils.BuildVersionUtils;
import com.google.android.accessibility.utils.FeatureSupport;
import com.google.android.accessibility.utils.FormFactorUtils;
import com.google.android.accessibility.utils.SettingsUtils;
import com.google.android.accessibility.utils.SharedPreferencesUtils;
import com.google.android.accessibility.utils.output.FailoverTextToSpeech;
import com.google.android.libraries.accessibility.utils.log.LogUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// TODO: Replace versionCode with versionName in TalkBackUpdateHelper.
/** Class provides Talkback update information */
public class TalkBackUpdateHelper {
  private static final String TAG = TalkBackUpdateHelper.class.getSimpleName();
  public static final String PREF_APP_VERSION = "app_version";

  /** Version codes below this are earlier Backtalk builds, not TalkBack versions. */
  private static final int BACKTALK_VERSION_CODE_MIN = 1_000_000;
  public static final String PREF_APP_PREV_VERSION_NAME = "app_prev_version_name";

  /** Whether {@link #moveToFasterDefaults} has run. */
  private static final String PREF_FASTER_DEFAULTS_DONE = "faster_defaults_done";

  /**
   * Harold one-shot flag for the 1.7 typing migration (D-25): stamped true in the same editor
   * commit as any rewrite, so the question is never revisited.
   */
  private static final String PREF_HAROLD_TYPING_STANDARD_MIGRATION_DONE =
      "pref_harold_typing_standard_migration_done";

  /**
   * Harold one-shot flag for the typing migration v2 (D-41 v2, per D-46: the migration only —
   * the 1.8 live assertion {@code assertTypingMethodMatchesStoredPreference} is DROPPED and
   * exists nowhere in this build).
   */
  private static final String PREF_HAROLD_TYPING_STANDARD_MIGRATION_V2_DONE =
      "pref_harold_typing_standard_migration_v2_done";

  /** Harold one-shot flag for the selector-clobber repair (D-40). */
  private static final String PREF_HAROLD_SELECTOR_CLOBBER_REPAIR_DONE =
      "pref_harold_selector_clobber_repair_done";

  /** Harold one-shot flag for the VoiceOver gesture-table migration (VO-1). */
  private static final String PREF_HAROLD_VOICEOVER_TABLE_MIGRATION_DONE =
      "pref_harold_voiceover_table_migration_done";

  /** Harold one-shot flag for the B13 stale-pref purge (2.2). */
  private static final String PREF_HAROLD_STALE_PREFS_PURGE_DONE =
      "pref_harold_stale_prefs_purge_done";

  /**
   * Pref keys owned by the Gemini / AiCore / other-AI-service subsystem excised in B12,
   * listed by the literal key strings the deleted code stored them under (the string
   * resources are gone with the subsystem, so there is nothing to reference — cf. the
   * surviving {@code "pref_gemini_api_key"} literal in SettingsBackup). Includes the
   * user's own Gemini and AI-service API keys: 2.2 does not keep credentials for a
   * feature that no longer exists. Purged by {@link #purgeStaleDictionaryAndGeminiPrefs}.
   */
  private static final String[] STALE_GEMINI_PREF_KEYS = {
    "pref_gemini_api_key",
    "pref_gemini_model",
    "pref_gemini_enabled_key",
    "pref_gemini_settings_key",
    "pref_gemini_repeat_opt_in_count_key",
    "pref_gemini_repeat_opt_in_pop_key",
    "pref_gemini_opt_in_show_dialog_key",
    "pref_gemini_opt_in_consent_key",
    "pref_gemini_opt_in_dissent_key",
    "pref_gemini_aicore_opt_in_show_dialog_key",
    "pref_gemini_aicore_opt_in_consent_key",
    "pref_gemini_aicore_opt_in_dissent_key",
    "pref_ai_service",
    "pref_ai_service_address",
    "pref_ai_service_model",
    "pref_ai_service_api_key",
    "pref_ai_core_update_accept_key",
    "pref_ai_core_update_request_key",
    "pref_ai_feature_download_accept_key",
    "pref_ai_feature_download_request_key",
    "pref_astrea_update_accept_key",
    "pref_astrea_update_request_key",
    "pref_auto_on_device_image_description_unlabelled_only_key",
    "pref_auto_on_devices_image_description_key",
    "pref_auto_summarize_view_key",
    "pref_detailed_image_description_key",
    "pref_opt_in_screen_overview_key",
    "pref_on_device_ai",
    "pref_on_device_ai_gpu",
    "pref_on_device_ai_ignore_memory_limits",
    "pref_on_device_ai_model",
    "pref_on_device_ai_provider",
    "pref_on_device_ai_short_prompts",
    "pref_on_device_ai_timeout_seconds",
  };

  /**
   * Harold rebuild gate bound (E-4): the Harold blocks below fire for any recorded previous
   * version below this value. The old fork's gates were {@code < 8} (the 1.7 migration; 1.7
   * shipped as versionCode 8) and {@code < 9} (the 1.8 blocks; 1.8 shipped as versionCode 9) —
   * those constants encode old-fork lineage semantics and are preserved in the block comments
   * below. On THIS repo's lineage they could never fire: the only previous versions that can
   * actually occur are {@link #VERSION_CODE_UNKNOWN} (a fresh install — old-fork installs
   * cannot cross repos; an Obtainium source switch arrives as a fresh install of this repo's
   * build, and fresh installs must take the UNKNOWN path so no migration runs), 10 (Harold
   * 2.0, this repo's first release; the 2.1 build carrying these blocks is versionCode 11)
   * and 11 (Harold 2.1; the 2.2 build carrying them is versionCode 12). The bound is
   * therefore the current lineage's next code, 12: it subsumes the old {@code < 9}
   * semantics for any hypothetical 1-9 value while actually firing for the 2.0 -> 2.1 and
   * 2.1 -> 2.2 upgrades. Blocks (1)-(4) are one-shot-flagged, so the widened bound does not
   * re-run them for anyone who already ran them under 2.1; block (5), the B13 stale-pref
   * purge, is the block the 11 -> 12 upgrade exists for. Each block's own one-shot flag
   * bounds it to exactly one run regardless.
   */
  private static final int HAROLD_REPAIR_PREVIOUS_VERSION_MAX_EXCLUSIVE = 12;

  /** The undefined previous version indicating that a user haven't upgraded TalkBack yet. */
  public static final int VERSION_CODE_UNKNOWN = -1;

  /** Time in milliseconds after initialization to delay the posting of TalkBack notifications. */
  private static final int NOTIFICATION_DELAY = 5000;

  /** Notification ID for the built-in gesture change notification. */
  private static final int BUILT_IN_GESTURE_CHANGE_NOTIFICATION_ID = 3;

  private static final int SIDE_TAP_REMOVED_CHANGE_NOTIFICATION_ID = 4;

  private final Handler handler = new Handler();
  private final List<Runnable> notificationRunnablePendingList = new ArrayList<>();

  private final TalkBackService service;
  private final NotificationManager notificationManager;
  private final SharedPreferences sharedPreferences;

  public TalkBackUpdateHelper(TalkBackService service) {
    this.service = service;
    notificationManager =
        (NotificationManager) this.service.getSystemService(Context.NOTIFICATION_SERVICE);
    sharedPreferences = SharedPreferencesUtils.getSharedPreferences(this.service);
  }

  public void checkUpdate() {

    showPendingNotifications();
    moveToFasterDefaults();
    turnOffAddedReadingControls();
    BatteryOptimizationCheck.check(service, sharedPreferences);
    PhoneticLetterMode.migrate(sharedPreferences, service.getResources());

    final int previousVersion = sharedPreferences.getInt(PREF_APP_VERSION, VERSION_CODE_UNKNOWN);
    String previousVersionName =
        sharedPreferences.getString(PREF_APP_PREV_VERSION_NAME, /* defValue= */ null);

    final PackageManager pm = service.getPackageManager();
    final int currentVersion;

    final PackageInfo packageInfo;
    try {
      packageInfo = pm.getPackageInfo(service.getPackageName(), 0);
      currentVersion = packageInfo.versionCode;
    } catch (NameNotFoundException e) {
      e.printStackTrace();
      return;
    }

    if (previousVersion == currentVersion) {
      return;
    }

    final Editor editor = sharedPreferences.edit();
    editor.putInt(PREF_APP_VERSION, currentVersion);
    editor.putString(PREF_APP_PREV_VERSION_NAME, packageInfo.versionName);

    // HAROLD (Stage J) — the five Harold one-shot blocks run HERE, ahead of the Backtalk
    // early return below, and that placement is load-bearing on this base: the early return
    // fires for every previousVersion below BACKTALK_VERSION_CODE_MIN that is not UNKNOWN,
    // which includes Harold's own 10 and 11, so any Harold block placed in the ladder
    // body below would never execute for the only upgraders who exist (2.0 -> 2.1,
    // 2.1 -> 2.2). The blocks queue
    // into this same shared editor: on the early-return path its apply() commits them, and
    // on the UNKNOWN path the ladder's final apply() does. Block order is the merged 1.8
    // final form's order: (1) 1.7 typing migration, (2) D-41 v2, (3) D-40 selector-clobber
    // repair, (4) VO-1 migration, (5) B13 stale-pref purge. Fresh installs
    // (VERSION_CODE_UNKNOWN) skip all five.
    if ((previousVersion != VERSION_CODE_UNKNOWN)
        && (previousVersion < HAROLD_REPAIR_PREVIOUS_VERSION_MAX_EXCLUSIVE)) {
      // (1) Harold 1.7 typing migration (D-25). Old-fork gate was previousVersion < 8.
      migrateTypingConfirmationToStandard(editor);
      // (2) Harold typing migration v2 (D-41 v2). Old-fork gate was previousVersion < 9.
      // Migration only — D-46 drops the live assertion entirely.
      migrateTypingConfirmationToStandardV2(editor);
      // (3) Harold selector-clobber repair (D-40; batches 6+8 are a unit — this repair
      // covers all four clobbered rows; the VO-1 migration below recognizes only the
      // up/down pair and must never be separated from this block). Old-fork gate < 9.
      repairSelectorClobberedGestures(editor);
      // (4) Harold VoiceOver gesture-table migration (VO-1): keyed on the recorded
      // preset, preserves deliberate overrides, never preserves the ladder clobber.
      // Old-fork gate < 9.
      migrateVoiceOverGestureTable(editor);
      // (5) Harold stale-pref purge (B13, 2.2): removes the stored prefs, key combos and
      // gesture assignments the excised dictionary (B11) and Gemini (B12) builds left
      // behind. This block is why the gate bound is 12: it must fire for 2.1 -> 2.2.
      purgeStaleDictionaryAndGeminiPrefs(editor);
    }

    // Earlier Backtalk builds used small version codes, which look like very old TalkBack versions.
    // Their settings are already current, so the upgrade steps below must not run for them.
    if (previousVersion != VERSION_CODE_UNKNOWN && previousVersion < BACKTALK_VERSION_CODE_MIN) {
      editor.apply();
      return;
    }

    // Revision 74 changes the gesture model added in revision 68.
    if ((previousVersion >= 68) && (previousVersion < 74)) {
      notifyUserOfGestureChanges();
    }

    // Revision 84 combines the TalkBack and continuous reading breakout
    // menus. References to the continuous reading menu are silently
    // remapped to the local breakout menu.
    if (previousVersion < 84) {
      remapContinuousReadingMenu();
    }

    // Revision 90 removes the "shake to read" checkbox preference and
    // replaces it with a list preference of shake velocity thresholds that
    // includes a default "Off" option.
    if (previousVersion < 90) {
      remapShakeToReadPref();
    }

    // Revision 97 moved granularity selection into a local context menu, so
    // the up-then-down and down-then-up gestures were remapped to help
    // users navigate past groups of things, like web content and lists.
    if ((previousVersion != VERSION_CODE_UNKNOWN) && (previousVersion < 97)) {
      notifyUserOfBuiltInGestureChanges();
    }

    // TalkBack 4.5 changes the default up and down gestures to prev/next navigation setting.
    if ((previousVersion != VERSION_CODE_UNKNOWN) && previousVersion < 40500000) {
      notifyUserOfBuiltInGestureChanges45();
    }

    // TalkBack 5.2 adds verbosity presets.
    if ((previousVersion != VERSION_CODE_UNKNOWN) && previousVersion < 50200000) {
      copyVerbosityActivePrefsToPresetCustom(editor);
    }

    // TalkBack 6.2 changes dump event settings.
    if ((previousVersion != VERSION_CODE_UNKNOWN) && (previousVersion < 60200000)) {
      remapDumpEventPref();
    }

    // TalkBack 8.1 remaps legacy pref values for revision 97 and the version is based on the
    // current config from cl/260661171.
    if ((previousVersion != VERSION_CODE_UNKNOWN) && (previousVersion < 60103761)) {
      remapUpDownGestures();
      notifyUserThatSideTapShortcutsRemoved();
    }

    // TalkBack 9.1 assigns more gestures for selector and reassigns the default values of selector
    // items.
    if (previousVersion != VERSION_CODE_UNKNOWN && previousVersion < 60111894) {
      SelectorController.resetSelectorPreferences(service);
    }

    if (FormFactorUtils.isAndroidWear()) {
      // TalkBack wear 12.1, Reset Log Level to default
      // The final version is talkback_12.1_wear3_RC00.
      if ((previousVersion != VERSION_CODE_UNKNOWN) && (previousVersion < 60121543)) {
        editor.remove(service.getString(R.string.pref_log_level_key));
        PreferencesActivityUtils.removeEditingKey(service.getApplicationContext());
      }
    } else {
      // TalkBack 12.2, Reset Log Level to default
      // 12.2.0.442723463 (talkback_12.2_4_RC04)
      if ((previousVersion != VERSION_CODE_UNKNOWN) && (previousVersion < 60123270)) {
        editor.remove(service.getString(R.string.pref_log_level_key));
        PreferencesActivityUtils.removeEditingKey(service.getApplicationContext());
      }
    }

    if (FormFactorUtils.isAndroidWear()) {
      // TalkBack wear 12.x, Reset voice command function to default (off)
      // The final version is talkback_12.1_wear3_RC00.
      if (previousVersion < 60121543) {
        editor.remove(
            service.getString(R.string.pref_show_context_menu_voice_commands_setting_key));
        editor.remove(service.getString(R.string.pref_shortcut_right_and_up_key));
      }
    }

    if (!FormFactorUtils.isAndroidWear()) {
      // TalkBack 13.0, activate the window transition delay reduction
      // 13.0.0.451114697 (talkback_13.0.1_RC05)
      if (previousVersion < 60124962) {
        if (FeatureSupport.supportsServiceControlOfGlobalAnimations()
            && sharedPreferences.contains(
                service.getString(R.string.pref_reduce_window_delay_key))) {
          // The turn-off animation feature is enabled by default in 13.0. But it needs extra
          // configuration to activate it by disabling animation for devices running on Pre-Android
          // T. For migration the devices which update to Android T before updating to Android 13,
          // we will turn on the feature, too.
          editor.remove(service.getString(R.string.pref_reduce_window_delay_key));
        }
      }
    }

    // Check upgrade from 13.0.1_RC12
    if (previousVersion < 60125046 && previousVersion >= 60124962) {
      if (BuildVersionUtils.isAtLeastT() && SettingsUtils.isAnimationDisabled(service)) {
        // Resume animation unconditionally
        service.setAnimationScale(1);
        if (sharedPreferences.contains(
            service.getString(R.string.pref_previous_global_window_animation_scale_key))) {
          editor
              .remove(service.getString(R.string.pref_previous_global_window_animation_scale_key))
              .apply();
        }
      }
    }

    // Check upgrade from 13.0.0.476250252 wear (talkback_13.0_wear_2_RC01) or prior to the version
    if (FormFactorUtils.isAndroidWear()) {
      if (previousVersion <= 60127376) {
        // Resets to default since the capital_letters doesn't support to set by the user in the
        // wear.
        SharedPreferencesUtils.putStringPref(
            sharedPreferences,
            service.getResources(),
            R.string.pref_capital_letters_key,
            service.getString(R.string.pref_capital_letters_default));

        // Resets to default since these gestures don't support in the wear.
        SharedPreferencesUtils.putStringPref(
            sharedPreferences,
            service.getResources(),
            R.string.pref_shortcut_2finger_3tap_hold_key,
            service.getString(R.string.pref_shortcut_2finger_3tap_hold_default));

        if (previousVersion != VERSION_CODE_UNKNOWN) {
          notifyGestureChange(
              R.string.default_action_changed_details,
              BUILT_IN_GESTURE_CHANGE_NOTIFICATION_ID,
              R.string.talkback_built_in_gesture_open_url,
              HELP_WEB_URL);
        }
      }

      // Check upgrade from 14.0.0.559398617 wear
      if (previousVersion != VERSION_CODE_UNKNOWN && previousVersion < 60133190) {
        // It represents that it is a user from old version. We regard it as that they already
        // finished the tutorial by default.
        sharedPreferences.edit().putBoolean(PREF_HAS_TRAINING_FINISHED, true).apply();
      }
    }

    // Show the continuous reading dialog again after talkback 14.2 because it includes new
    // information on volume control.
    // TODO: b/315045023 - Use constants for version code in TalkBackUpdateHelper.
    if (previousVersion != VERSION_CODE_UNKNOWN && previousVersion < 60134318) {
      FullScreenReadDialog.removeLegacyShowDialogPreference(service);
    }

    // TODO: If update user is real TalkBack user, the update user won't see tutorial.
    // Hide "Speak all progress updates" when updating to 15.0
    if (previousVersion != VERSION_CODE_UNKNOWN) {
      editor
          .putBoolean(PREF_HAS_TRAINING_FINISHED, true)
          .remove(PREF_HAS_ONBOARDING_FINISHED)
          .apply();
      if (DISABLE_FREQUENT_UPDATE_UI) {
        sharedPreferences
            .edit()
            .remove(service.getString(R.string.pref_allow_frequent_content_change_announcement_key))
            .apply();
      }
      // Set speak punctuation verbosity All if the legacy preference was enabled.
      final boolean speakPunctuationLegacy =
          sharedPreferences.getBoolean(service.getString(R.string.pref_punctuation_key), false);
      if (speakPunctuationLegacy) {
        String[] punctuationValues =
            service.getResources().getStringArray(R.array.pref_punctuation_values);
        sharedPreferences
            .edit()
            .putString(service.getString(R.string.pref_punctuation_verbosity), punctuationValues[0])
            .putBoolean(service.getString(R.string.pref_punctuation_key), false)
            .apply();
      }
      // Disabled show water settings for genuine update users.
      if ((SharedPreferencesUtils.getFloatFromStringPref(
                  sharedPreferences,
                  service.getResources(),
                  R.string.pref_speech_rate_key,
                  R.string.pref_speech_rate_default)
              > Float.parseFloat(service.getString(R.string.pref_speech_rate_default))
          || sharedPreferences.getBoolean(
              service.getString(R.string.has_training_page_switched), false))) {
        sharedPreferences
            .edit()
            .putBoolean(service.getString(R.string.pref_show_exit_watermark_key), false)
            .apply();
      }
    }

    // Update key combo model.
    KeyComboManager keyComboManager = service.getKeyComboManager();
    if (keyComboManager != null) {
      keyComboManager.getKeyComboModel().updateVersion(previousVersion);
    }

    TalkBackUpdateManager talkBackUpdateManager = new TalkBackUpdateManager();
    talkBackUpdateManager.startMigration(packageInfo.versionName, previousVersionName);

    editor.apply();
  }

  /**
   * Adds the notification to the pending list for later flushing.
   *
   * @param notification The notification to show.
   * @param notificationId The notification id.
   */
  private void addNotificationToPendingList(Notification notification, int notificationId) {
    NotificationPosterRunnable runnable =
        new NotificationPosterRunnable(notification, notificationId);
    notificationRunnablePendingList.add(runnable);
  }

  /** Flushes the pending notifications. */
  public void flushPendingNotification() {
    notificationRunnablePendingList.forEach(
        runnable -> handler.postDelayed(runnable, NOTIFICATION_DELAY));
    notificationRunnablePendingList.clear();
  }

  /**
   * Harold 1.7 one-time typing migration (D-25): rewrites the stored typing confirmation only
   * when it holds the exact old Touch Typing value "1" ({@code typing_type_lift_to_type}),
   * replacing it with Standard Typing "0". A stored "2" is left untouched by this block (v2
   * below is the block that covers it), as is an absent key. The one-shot flag is stamped into
   * the same editor commit whether or not a rewrite was needed. Note, this method does not
   * commit the Editor.
   *
   * <p>Adaptation to this base: the baseline has no {@code typing_type_double_tap} string
   * resource; the canonical values are the literal items of {@code
   * pref_typing_types_talkback_values} ("0", "1", "2", "3", in order), so the standard value
   * is read from that array's first item rather than from a named resource.
   */
  private void migrateTypingConfirmationToStandard(Editor editor) {
    if (sharedPreferences.getBoolean(PREF_HAROLD_TYPING_STANDARD_MIGRATION_DONE, false)) {
      return;
    }
    final String typingKey = service.getString(R.string.pref_typing_confirmation_key);
    if (service
        .getString(R.string.typing_type_lift_to_type)
        .equals(sharedPreferences.getString(typingKey, /* defValue= */ null))) {
      editor.putString(typingKey, typingValueAt(0));
    }
    editor.putBoolean(PREF_HAROLD_TYPING_STANDARD_MIGRATION_DONE, true);
  }

  /**
   * Harold typing migration v2 (D-41 v2, D-46 form): rewrites the stored typing confirmation
   * when it holds either lift value — "1" ({@code typing_type_lift_to_type}, Touch Typing) or
   * "2" ({@link FocusProcessorForTapAndTouchExploration#FORCE_LIFT_TO_TYPE_ON_IME}, Direct
   * Touch Typing) — replacing it with Standard Typing "0". Standard Typing is Harold's
   * required mode, and the 1.7 migration's narrower scope is the gap this closes. The v2
   * one-shot flag is stamped into the same editor commit whether or not a rewrite was needed.
   * Note, this method does not commit the Editor. There is deliberately NO live assertion
   * anywhere in the service (D-46): the migration alone is the fix.
   */
  private void migrateTypingConfirmationToStandardV2(Editor editor) {
    if (sharedPreferences.getBoolean(PREF_HAROLD_TYPING_STANDARD_MIGRATION_V2_DONE, false)) {
      return;
    }
    final String typingKey = service.getString(R.string.pref_typing_confirmation_key);
    final String storedValue = sharedPreferences.getString(typingKey, /* defValue= */ null);
    if (service.getString(R.string.typing_type_lift_to_type).equals(storedValue)
        || String.valueOf(FocusProcessorForTapAndTouchExploration.FORCE_LIFT_TO_TYPE_ON_IME)
            .equals(storedValue)) {
      editor.putString(typingKey, typingValueAt(0));
    }
    editor.putBoolean(PREF_HAROLD_TYPING_STANDARD_MIGRATION_V2_DONE, true);
  }

  /** Returns item {@code index} of the baseline's canonical typing-values array. */
  private String typingValueAt(int index) {
    return service.getResources().getStringArray(R.array.pref_typing_types_talkback_values)[
        index];
  }

  /**
   * Harold one-time selector-clobber repair (D-40): restores the gesture-assignment rows the
   * upstream selector step ({@code SelectorController.assignSelectorShortcuts}) rewrote with
   * the TalkBack meanings. The repair is driven by the selector step's own arrays, so it
   * covers exactly the keys that step writes — all FOUR divergent rows on this base
   * (three-finger swipe down/up/right/left; see the Stage J re-proof): for each, if the stored
   * gesture-set-0 value still equals the selector-written value AND the recorded preset's
   * table assigns that key a different action, the preset's action is restored. Only the
   * exact selector-written value is treated as damage; any other stored value is the user's
   * own assignment and is left untouched. Gesture set 1 is never read: the selector step
   * writes only the raw (set-0) keys. The one-shot flag is stamped into the same editor
   * commit whether or not a restore was needed. Note, this method does not commit the Editor.
   */
  private void repairSelectorClobberedGestures(Editor editor) {
    if (sharedPreferences.getBoolean(PREF_HAROLD_SELECTOR_CLOBBER_REPAIR_DONE, false)) {
      return;
    }
    final String recordedPreset =
        sharedPreferences.getString(
            service.getString(R.string.pref_harold_gesture_preset_key),
            service.getString(R.string.pref_harold_gesture_preset_default));
    final String[] selectorGestures =
        service.getResources().getStringArray(R.array.initial_selector_gestures);
    final String[] selectorValues =
        service.getResources().getStringArray(R.array.selector_shortcut_values);
    if (selectorGestures.length == selectorValues.length) {
      for (int i = 0; i < selectorGestures.length; i++) {
        final String presetAction =
            GesturePresetManager.getPresetActionForPrefKey(
                service, recordedPreset, selectorGestures[i]);
        if (presetAction != null
            && !presetAction.equals(selectorValues[i])
            && selectorValues[i].equals(
                sharedPreferences.getString(selectorGestures[i], /* defValue= */ null))) {
          editor.putString(selectorGestures[i], presetAction);
        }
      }
    }
    editor.putBoolean(PREF_HAROLD_SELECTOR_CLOBBER_REPAIR_DONE, true);
  }

  /**
   * Harold one-time VoiceOver gesture-table migration (VO-1, Decision 24, as amended by D-40
   * item 5): if the recorded gesture preset is VoiceOver Familiar, queues the genuine
   * VoiceOver column into the stored assignments row by row — see {@link
   * GesturePresetManager#migrateVoiceOverAssignments} for the row rule (old shared-table
   * values move; deliberate overrides are preserved; the ladder's own selector writes are
   * never mistaken for overrides — and for the left/right rows, which that migration does
   * not recognize as clobber, the repair block above is the covering mechanism: the two
   * blocks are a unit and must never be separated). The one-shot flag is stamped into the
   * same editor commit whether or not the recorded preset is VoiceOver. Note, this method
   * does not commit the Editor.
   */
  private void migrateVoiceOverGestureTable(Editor editor) {
    if (sharedPreferences.getBoolean(PREF_HAROLD_VOICEOVER_TABLE_MIGRATION_DONE, false)) {
      return;
    }
    GesturePresetManager.migrateVoiceOverAssignments(service, sharedPreferences, editor);
    editor.putBoolean(PREF_HAROLD_VOICEOVER_TABLE_MIGRATION_DONE, true);
  }

  /**
   * Harold one-time stale-pref purge (B13, 2.2): removes what the builds before 2.2 left in
   * the shared preferences that 2.2 no longer owns.
   *
   * <p>The pronunciation dictionary: the 2.1 build's dictionary implementation is excised
   * (B11) and 2.2 ships a new engine (B13) under the same two pref keys, so the values the
   * 2.1 build stored are removed and the new engine starts from its factory state (no
   * stored entries means the Bata -> beta seed applies at read time; the switch defaults
   * to on).
   *
   * <p>Gemini: the whole subsystem is excised (B12), resources and all, so its pref keys
   * are removed by literal name — see {@link #STALE_GEMINI_PREF_KEYS}. Stored Gemini key
   * combos go too: the key-combo models persist one entry per shortcut under derived
   * keys, and {@code KeyComboModel.updateVersion()} never runs on this upgrade path (it
   * sits below the early return), so the describe-image and screen-overview entries of
   * both models are removed here by their derived keys — the code key plus both
   * trigger-modifier variants, since which variant is live depends on a feature flag.
   * Stored Gemini gesture assignments: gesture prefs store the action value itself, and
   * the {@code SCREEN_OVERVIEW} / {@code DESCRIBE_IMAGE} values (their string resources
   * were deleted in B12) are dead assignments, so any pref still holding one is removed,
   * returning that gesture to its default.
   *
   * <p>The one-shot flag is stamped into the same editor commit whether or not anything
   * was present to remove. Note, this method does not commit the Editor.
   */
  private void purgeStaleDictionaryAndGeminiPrefs(Editor editor) {
    if (sharedPreferences.getBoolean(PREF_HAROLD_STALE_PREFS_PURGE_DONE, false)) {
      return;
    }
    // The dictionary's two prefs: the new engine owns the keys, not the 2.1 values.
    editor.remove(service.getString(R.string.pref_harold_pronunciation_enabled_key));
    editor.remove(service.getString(R.string.pref_harold_pronunciation_entries_key));
    // Gemini / AiCore / other-AI-service prefs, by the literal keys the deleted code used.
    for (String key : STALE_GEMINI_PREF_KEYS) {
      editor.remove(key);
    }
    // Stored Gemini key combos, under both key-combo models' derived keys.
    for (String prefix :
        new String[] {NewKeyComboModel.PREF_KEY_PREFIX, DefaultKeyComboModel.PREF_KEY_PREFIX}) {
      for (int shortcutResId :
          new int[] {
            R.string.keycombo_shortcut_global_describe_image,
            R.string.keycombo_shortcut_global_screen_overview
          }) {
        String shortcutKey = service.getString(shortcutResId);
        editor.remove(TalkBackSharedPreferencesUtils.getKeyForKeyComboCode(prefix, shortcutKey));
        editor.remove(
            TalkBackSharedPreferencesUtils.getKeyForTriggerModifierUsed(
                prefix, shortcutKey, /* isBrowseModeFlagElabned= */ true));
        editor.remove(
            TalkBackSharedPreferencesUtils.getKeyForTriggerModifierUsed(
                prefix, shortcutKey, /* isBrowseModeFlagElabned= */ false));
      }
    }
    // Stored Gemini gesture assignments: any pref whose value is one of the dead actions.
    for (Map.Entry<String, ?> entry : sharedPreferences.getAll().entrySet()) {
      if ("SCREEN_OVERVIEW".equals(entry.getValue())
          || "DESCRIBE_IMAGE".equals(entry.getValue())) {
        editor.remove(entry.getKey());
      }
    }
    editor.putBoolean(PREF_HAROLD_STALE_PREFS_PURGE_DONE, true);
  }

  /**
   * Changes to use one single pref as dump event bit mask instead of having one pref per event
   * type.
   */
  private void remapDumpEventPref() {
    Resources resources = service.getResources();
    int[] eventTypes = AccessibilityEventUtils.getAllEventTypes();

    int eventDumpMask = 0;
    Editor editor = sharedPreferences.edit();

    for (int eventType : eventTypes) {
      String prefKey = resources.getString(R.string.pref_dump_event_key_prefix, eventType);
      if (sharedPreferences.getBoolean(prefKey, false)) {
        eventDumpMask |= eventType;
      }
      editor.remove(prefKey);
    }

    if (eventDumpMask != 0) {
      editor.putInt(resources.getString(R.string.pref_dump_event_mask_key), eventDumpMask);
    }

    editor.apply();
  }

  /** Copies preferences from the old preference keys, to preference keys for preset "custom". */
  private void copyVerbosityActivePrefsToPresetCustom(SharedPreferences.Editor editor) {
    Resources resources = service.getResources();
    String presetName = resources.getString(R.string.pref_verbosity_preset_value_custom);

    // Copy boolean preferences.
    copyPreferenceBoolean(
        editor, presetName, R.string.pref_a11y_hints_key, R.bool.pref_a11y_hints_default);
    copyPreferenceBoolean(
        editor,
        presetName,
        R.string.pref_speak_container_element_positions_key,
        R.bool.pref_speak_container_element_positions_default);
    copyPreferenceBoolean(
        editor, presetName, R.string.pref_speak_roles_key, R.bool.pref_speak_roles_default);
    copyPreferenceBoolean(
        editor,
        presetName,
        R.string.pref_speak_system_window_titles_key,
        R.bool.pref_speak_system_window_titles_default);
    copyPreferenceBoolean(
        editor,
        presetName,
        R.string.pref_phonetic_letters_key,
        R.bool.pref_phonetic_letters_default);
    copyPreferenceBoolean(
        editor, presetName, R.string.pref_intonation_key, R.bool.pref_intonation_default);
    copyPreferenceBoolean(
        editor, presetName, R.string.pref_screenoff_key, R.bool.pref_screenoff_default);

    // Copy string preferences.
    copyPreferenceString(
        editor,
        presetName,
        R.string.pref_keyboard_echo_on_screen_key,
        R.string.pref_keyboard_echo_default);

    // Set preset to custom.
    editor.putString(
        resources.getString(R.string.pref_verbosity_preset_key),
        resources.getString(R.string.pref_verbosity_preset_value_custom));
  }

  private void copyPreferenceBoolean(
      SharedPreferences.Editor editor, String presetName, int prefKeyId, int prefDefaultId) {
    Resources resources = service.getResources();
    String key = resources.getString(prefKeyId);
    boolean valueDefault = resources.getBoolean(prefDefaultId);
    boolean value = sharedPreferences.getBoolean(key, valueDefault);
    String keyForVerbosity = VerbosityPreferences.toVerbosityPrefKey(presetName, key);
    editor.putBoolean(keyForVerbosity, value);
  }

  private void copyPreferenceString(
      SharedPreferences.Editor editor, String presetName, int prefKeyId, int prefDefaultId) {
    Resources resources = service.getResources();
    String key = resources.getString(prefKeyId);
    String valueDefault = resources.getString(prefDefaultId);
    String value = sharedPreferences.getString(key, valueDefault);
    String keyForVerbosity = VerbosityPreferences.toVerbosityPrefKey(presetName, key);
    editor.putString(keyForVerbosity, value);
  }

  private void notifyUserThatSideTapShortcutsRemoved() {

    // Only show notification if shake or side-tap were enabled.
    Resources resources = service.getResources();
    boolean enabled =
        !sharedPreferences
            .getString(
                resources.getString(R.string.pref_shortcut_single_tap_key),
                resources.getString(R.string.pref_shortcut_single_tap_default))
            .equals(resources.getString(R.string.shortcut_value_unassigned));
    enabled |=
        !sharedPreferences
            .getString(
                resources.getString(R.string.pref_shortcut_double_tap_key),
                resources.getString(R.string.pref_shortcut_double_tap_default))
            .equals(resources.getString(R.string.shortcut_value_unassigned));
    enabled |=
        (0
            < SharedPreferencesUtils.getIntFromStringPref(
                sharedPreferences,
                resources,
                R.string.pref_shake_to_read_threshold_key,
                R.string.pref_shake_to_read_threshold_default));
    if (!enabled) {
      return;
    }

    notifyGestureChange(
        R.string.side_tap_shortcuts_removed_details, SIDE_TAP_REMOVED_CHANGE_NOTIFICATION_ID);
  }

  /**
   * Moves users who kept the old 300 ms touch focus delay or left low-latency audio off to the
   * faster defaults, once. The settings screen saved those defaults, so changing them in resources
   * alone wouldn't reach these users. Other choices are left alone.
   */
  /** Whether {@link #turnOffAddedReadingControls} has run. */
  private static final String PREF_READING_CONTROLS_OFF_DONE = "reading_controls_off_done";

  /**
   * Turns off, once, the reading controls that Backtalk turned on by itself: wrap around and lift to
   * activate, which used to be on by default, and the focus delay controls, which TalkBack added the
   * first time the user changed a delay. They're off by default now, and the settings screen saved
   * the old defaults, so changing them in resources alone wouldn't reach these users.
   */
  private void turnOffAddedReadingControls() {
    if (sharedPreferences.getBoolean(PREF_READING_CONTROLS_OFF_DONE, false)) {
      return;
    }
    Editor editor = sharedPreferences.edit();
    editor.remove(service.getString(R.string.pref_selector_wrap_around_key));
    editor.remove(service.getString(R.string.pref_selector_change_lift_to_activate_key));
    if (sharedPreferences.getBoolean(
        service.getString(R.string.pref_touch_focus_time_out_first_update_key), false)) {
      editor.remove(service.getString(R.string.pref_selector_change_touch_focus_latency_key));
    }
    if (sharedPreferences.getBoolean(
        service.getString(R.string.pref_typing_focus_time_out_first_update_key), false)) {
      editor.remove(service.getString(R.string.pref_selector_change_typing_focus_latency_key));
    }
    editor.putBoolean(PREF_READING_CONTROLS_OFF_DONE, true).apply();
  }

  private void moveToFasterDefaults() {
    if (sharedPreferences.getBoolean(PREF_FASTER_DEFAULTS_DONE, false)) {
      return;
    }
    Editor editor = sharedPreferences.edit();
    String touchFocusKey = service.getString(R.string.pref_touch_focus_time_out_key);
    if ("300".equals(sharedPreferences.getString(touchFocusKey, null))) {
      editor.remove(touchFocusKey);
    }
    if (!sharedPreferences.getBoolean(FailoverTextToSpeech.PREF_LOW_LATENCY_AUDIO_KEY, true)) {
      editor.remove(FailoverTextToSpeech.PREF_LOW_LATENCY_AUDIO_KEY);
    }
    editor.putBoolean(PREF_FASTER_DEFAULTS_DONE, true).apply();
  }

  private void showPendingNotifications() {
    // Revision 74 changes the gesture model for Jelly Bean and above.
    // This flag is used to ensure they accept the notification of this
    // change.
    final boolean userMustAcceptGestureChange =
        sharedPreferences.getBoolean(
            service.getString(R.string.pref_must_accept_gesture_change_notification), false);

    if (userMustAcceptGestureChange) {
      // Build the intent for when the notification is clicked.
      final Intent notificationIntent =
          new Intent(service, GestureChangeNotificationActivity.class);
      notificationIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
      notificationIntent.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
      notificationIntent.setPackage(TALKBACK_PACKAGE);

      addNotificationToPendingList(
          buildGestureChangeNotification(notificationIntent), GESTURE_CHANGE_NOTIFICATION_ID);
    }
  }

  /**
   * Persists old default gestures (or preserves explicit user-defined gestures) and posts the
   * gesture change notification.
   */
  private void notifyUserOfGestureChanges() {
    final Editor editor = sharedPreferences.edit();

    // Manually persist old defaults until the user acknowledges the change.
    deprecateStringPreference(
        editor,
        R.string.pref_shortcut_down_and_left_key,
        R.string.pref_deprecated_shortcut_down_and_left_default);
    deprecateStringPreference(
        editor,
        R.string.pref_shortcut_down_and_right_key,
        R.string.pref_deprecated_shortcut_down_and_right_default);
    deprecateStringPreference(
        editor,
        R.string.pref_shortcut_up_and_left_key,
        R.string.pref_deprecated_shortcut_up_and_left_default);
    deprecateStringPreference(
        editor,
        R.string.pref_shortcut_up_and_right_key,
        R.string.pref_deprecated_shortcut_up_and_right_default);

    // Flag that this user needs to get through the notification flow.
    editor.putBoolean(
        service.getString(R.string.pref_must_accept_gesture_change_notification), true);

    editor.apply();

    // Build the intent for when the notification is clicked.
    final Intent notificationIntent = new Intent(service, GestureChangeNotificationActivity.class);
    notificationIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    notificationIntent.addFlags(Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    notificationIntent.setPackage(TALKBACK_PACKAGE);

    addNotificationToPendingList(
        buildGestureChangeNotification(notificationIntent), GESTURE_CHANGE_NOTIFICATION_ID);
  }

  private void notifyUserOfBuiltInGestureChanges() {
    notifyGestureChange(
        R.string.talkback_built_in_gesture_change_details, BUILT_IN_GESTURE_CHANGE_NOTIFICATION_ID);
  }

  private void notifyUserOfBuiltInGestureChanges45() {
    // Expected behavior:
    // 1. If user has changed neither up nor down: clear both prefs (reset to default).
    //    User will see a change only in this case, so present a notification.
    // 2. If user has changed either setting, make sure that the gesture behavior stays the
    //    same (even if the user has changed one gesture and not the other).

    // Set the up and down gestures to the old defaults if the user hasn't modified them yet.
    final Editor editor = sharedPreferences.edit();
    deprecateStringPreference(
        editor, R.string.pref_shortcut_up_key, R.string.pref_deprecated_shortcut_up);
    deprecateStringPreference(
        editor, R.string.pref_shortcut_down_key, R.string.pref_deprecated_shortcut_down);
    editor.apply();

    // Are the preferences both equal to the old default?
    String upPrefKey = service.getString(R.string.pref_shortcut_up_key);
    String downPrefKey = service.getString(R.string.pref_shortcut_down_key);
    String upPrefDeprecated = service.getString(R.string.pref_deprecated_shortcut_up);
    String downPrefDeprecated = service.getString(R.string.pref_deprecated_shortcut_down);

    // Only reset prefs if the user has changed at least one of them to a non-default value.
    boolean prefsMatchDeprecated =
        upPrefDeprecated.equals(sharedPreferences.getString(upPrefKey, null))
            && downPrefDeprecated.equals(sharedPreferences.getString(downPrefKey, null));
    if (prefsMatchDeprecated) {
      editor.remove(upPrefKey);
      editor.remove(downPrefKey);
      editor.apply();

      notifyGestureChange(
          R.string.talkback_built_in_gesture_change_details_45,
          BUILT_IN_GESTURE_CHANGE_NOTIFICATION_ID);
    }
  }

  private Notification buildGestureChangeNotification(Intent clickIntent) {
    final PendingIntent pendingIntent =
        PendingIntent.getActivity(
            service,
            0,
            clickIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

    final String ticker = service.getString(R.string.notification_title_talkback_gestures_changed);
    final String contentTitle =
        service.getString(R.string.notification_title_talkback_gestures_changed);
    final String contentText =
        service.getString(R.string.notification_message_talkback_gestures_changed);
    return NotificationUtils.createNotification(
        service, ticker, contentTitle, contentText, pendingIntent);
  }

  /**
   * Posts a notification to notify default gestures are changed and starts {@link
   * NotificationActivity} to shows a notification dialog when the notification is clicked.
   *
   * @param messageResId A string resource ID of message to show in the notification dialog.
   * @param notificationId An identifier of this notification.
   */
  private void notifyGestureChange(int messageResId, int notificationId) {
    notifyGestureChange(messageResId, notificationId, android.R.string.ok, null);
  }

  /**
   * Posts a notification to notify default gestures are changed and starts {@link
   * NotificationActivity} to shows a notification dialog when the notification is clicked.
   *
   * @param messageResId A string resource ID of message to show in the notification dialog.
   * @param notificationId An identifier of this notification.
   * @param buttonTextResId The text id in the button of this notification.
   * @param url The url to launch web from the button in this notification.
   */
  private void notifyGestureChange(
      int messageResId, int notificationId, int buttonTextResId, @Nullable String url) {
    // Build the intent to run NotificationActivity when the notification is clicked.
    final Intent notificationIntent =
        NotificationActivity.createStartIntent(
            service,
            R.string.notification_title_talkback_gestures_changed,
            messageResId,
            notificationId,
            buttonTextResId,
            url);

    // Build notification, and run it after a delay.
    addNotificationToPendingList(
        buildGestureChangeNotification(notificationIntent), notificationId);
  }

  /**
   * Persist an old default String preference that the user has set or, if none, the old default
   * value. Note, this method does not commit the Editor.
   *
   * @param editor The Editor for the given SharedPreferences
   * @param resIdPrefKey The resource ID of the preference key to update
   * @param deprecatedDefaultResId The old default value for the preference
   */
  private void deprecateStringPreference(
      Editor editor, int resIdPrefKey, int deprecatedDefaultResId) {
    final String key = service.getString(resIdPrefKey);
    final String oldDefault = service.getString(deprecatedDefaultResId);
    final String userSetOrOldDefault = sharedPreferences.getString(key, oldDefault);

    editor.putString(key, userSetOrOldDefault);
  }

  /**
   * Replaces any user-defined gesture mappings that reference the continuous reading menu with the
   * local breakout menu.
   */
  private void remapContinuousReadingMenu() {
    final Editor editor = sharedPreferences.edit();
    final String targetValue = "READ_ALL_BREAKOUT";
    final String replaceValue = "LOCAL_BREAKOUT";
    final int[] gestureKeys = {
      R.string.pref_shortcut_down_and_left_key,
      R.string.pref_shortcut_down_and_right_key,
      R.string.pref_shortcut_left_and_down_key,
      R.string.pref_shortcut_left_and_up_key,
      R.string.pref_shortcut_right_and_down_key,
      R.string.pref_shortcut_right_and_up_key,
      R.string.pref_shortcut_up_and_left_key,
      R.string.pref_shortcut_up_and_right_key
    };

    for (int key : gestureKeys) {
      final String prefKey = service.getString(key);
      if (sharedPreferences.getString(prefKey, "").equals(targetValue)) {
        editor.putString(prefKey, replaceValue);
      }
    }

    editor.apply();
  }

  /**
   * Handles the conversion from the check box preference to the list preference for the shake to
   * read feature. Users who have previously enabled the shake to read feature will be switched to
   * the medium velocity threshold.
   */
  private void remapShakeToReadPref() {
    final boolean oldPrefOn =
        SharedPreferencesUtils.getBooleanPref(
            sharedPreferences,
            service.getResources(),
            R.string.pref_shake_to_read_key,
            R.bool.pref_shake_to_read_default);

    if (oldPrefOn) {
      final Editor editor = sharedPreferences.edit();
      editor.putString(
          service.getString(R.string.pref_shake_to_read_threshold_key),
          service.getString(R.string.pref_shake_to_read_threshold_conversion_default));
      editor.putBoolean(service.getString(R.string.pref_shake_to_read_key), false);
      editor.apply();
    }
  }

  /**
   * Revision 97 re-defines the default action of the up-then-down and down-then-up gestures, and
   * uses runtime logic to convert old to new gestures. This update removes the runtime logic, and
   * remaps legacy actions to up-then-down and down-then-up if user doesn't change these values.
   */
  private void remapUpDownGestures() {
    String shortcutUpAndDownKey = service.getString(R.string.pref_shortcut_up_and_down_key);
    String shortcutDownAndUpKey = service.getString(R.string.pref_shortcut_down_and_up_key);
    boolean hasPrefDefaultUpAndDownKey = sharedPreferences.contains(shortcutUpAndDownKey);
    boolean hasPrefDefaultDownAndUpKey = sharedPreferences.contains(shortcutDownAndUpKey);

    if (hasPrefDefaultUpAndDownKey && hasPrefDefaultDownAndUpKey) {
      return;
    }

    // Gets legacy pref key before Revision 97
    if (sharedPreferences.contains(
        service.getString(R.string.pref_two_part_vertical_gestures_key))) {
      String pref =
          sharedPreferences.getString(
              service.getString(R.string.pref_two_part_vertical_gestures_key),
              service.getString(R.string.value_two_part_vertical_gestures_jump));
      if (pref.equals(service.getString(R.string.value_two_part_vertical_gestures_jump))) {
        if (!hasPrefDefaultUpAndDownKey) {
          LogUtils.d(TAG, "update up-then-down gesture value from legacy jump pref.");
          sharedPreferences
              .edit()
              .putString(
                  shortcutUpAndDownKey, service.getString(R.string.shortcut_value_first_in_screen))
              .apply();
        }
        if (!hasPrefDefaultDownAndUpKey) {
          LogUtils.d(TAG, "update down-then-up gesture value from legacy jump pref.");
          sharedPreferences
              .edit()
              .putString(
                  shortcutDownAndUpKey, service.getString(R.string.shortcut_value_last_in_screen))
              .apply();
        }
      } else if (pref.equals(service.getString(R.string.value_two_part_vertical_gestures_cycle))) {
        if (!hasPrefDefaultUpAndDownKey) {
          LogUtils.d(TAG, "update up-then-down gesture value from legacy cycle pref.");
          sharedPreferences
              .edit()
              .putString(
                  shortcutUpAndDownKey,
                  service.getString(R.string.shortcut_value_previous_granularity))
              .apply();
        }
        if (!hasPrefDefaultDownAndUpKey) {
          LogUtils.d(TAG, "update down-then-up gesture value from legacy cycle pref.");
          SharedPreferencesUtils.putStringPref(
              sharedPreferences,
              shortcutDownAndUpKey,
              service.getString(R.string.shortcut_value_next_granularity));
        }
      }
    }
  }

  /**
   * Runnable used for posting notifications to the {@link NotificationManager} after a short delay.
   */
  private class NotificationPosterRunnable implements Runnable {
    private final Notification notification;
    private final int id;

    NotificationPosterRunnable(Notification n, int id) {
      notification = n;
      this.id = id;
    }

    @Override
    public void run() {
      if (NotificationUtils.hasPostNotificationPermission(service)) {
        notificationManager.notify(id, notification);
      } else {
        NotificationUtils.requestPostNotificationPermissionIfNeeded(
            service,
            new BroadcastReceiver() {
              @Override
              public void onReceive(Context context, Intent intent) {
                String[] permissions = intent.getStringArrayExtra(PERMISSIONS);
                boolean requestPostNotificationPermission =
                    stream(permissions)
                        .anyMatch(p -> TextUtils.equals(p, permission.POST_NOTIFICATIONS));

                if (requestPostNotificationPermission) {
                  context.unregisterReceiver(this);
                  if (NotificationUtils.hasPostNotificationPermission(context)) {
                    notificationManager.notify(id, notification);
                  }
                }
              }
            });
      }
    }
  }
}
