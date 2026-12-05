/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.android.accessibility.talkback.gesture;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import com.google.android.accessibility.talkback.R;

/**
 * HAROLD (layer 4, Batch M): the gesture presets — Harold Hybrid, TalkBack Familiar and
 * VoiceOver Familiar (the gesture map's "Presets" section).
 *
 * <p>A preset is a <b>complete write</b> of the {@code pref_shortcut_*} key set: {@link
 * #applyPreset} writes every key in {@link #PRESET_TABLE}, for both gesture sets, plus
 * the Back-mode preference (the presets' one cross-page value: TalkBack Familiar needs
 * the angle door live for its down-then-left Back binding to work, because {@link
 * GestureShortcutMapping} gates that binding on the Back-mode preference), plus the
 * recorded preset key itself — all in one editor transaction, so a preset can never
 * land half-applied. {@link GestureShortcutMapping} reloads its map on any preference
 * change, so an application takes effect live.
 *
 * <p>The table's key set equals the {@code TalkBackGesture} enum's key set exactly (54
 * keys; verified at staging time against the enum, the {@code pref_shortcut_keys}
 * array, and both {@code donottranslate.xml} default tables — see BATCH-M-NOTES.md).
 * The Hybrid column is the shipped state: it equals the current {@code
 * pref_shortcut_*_default} resources row for row, so applying Harold Hybrid and
 * removing the keys (what Reset does) land on the same map. The TalkBack Familiar
 * column is the pre-layer-4 base table, captured from the pristine {@code
 * donottranslate.xml}; the four gestures TalkBack does not have are handled per flag
 * M-2 in the batch notes. EXCEPTION (Stage F2, James's restated three-finger
 * tap-family ruling, which wins over the base-table provenance): the three-finger
 * single/double/triple-tap rows carry Harold's bindings (where_am_i /
 * toggle_speech / show_hide_screen) in ALL THREE columns, so the TalkBack column
 * no longer matches the pristine base table on exactly those three rows (base:
 * talkback_breakout / copy / paste). See F2-d21/STAGE.md §3. The VoiceOver
 * Familiar column was a copy of the Hybrid
 * column through 1.7 (flag M-1); in 1.8 it is a genuine VoiceOver table (Decision 24,
 * batch VO-1): eighteen rows differ from Hybrid — the one-finger two-direction and
 * angle gestures and the four-finger swipes are unassigned (VoiceOver has neither
 * family), and the two-finger horizontal swipes do container navigation instead of
 * TalkBack's directional scrolling. The two one-finger two-direction flick rows
 * (left_and_right / right_and_left) were carried as scroll back/forward through 1.8
 * under an UNKNOWN flag; James's post-1.8 settlement (2026-12-05, his guarantee:
 * VoiceOver has no one-finger flick scrolling — they do NOTHING) unassigns them in
 * this column on the rebuild. Hybrid/TalkBack keep them as shipped. An install that selected VoiceOver Familiar
 * before 1.8 holds the old shared-table assignments; {@link
 * #migrateVoiceOverAssignments} moves them to this column on the 1.8 update,
 * preserving deliberate overrides.
 */
public final class GesturePresetManager {

  /**
   * The number of gesture sets a preset writes. {@code GestureShortcutMapping}'s own
   * constant is private; the set count is 2 per the {@code pref_gesture_set} registry
   * (the same hardcode Batch I's reset uses).
   */
  public static final int NUMBER_OF_GESTURE_SETS = 2;

  // Column indexes into PRESET_TABLE rows (column 0 is the preference key).
  private static final int COLUMN_HYBRID = 1;
  private static final int COLUMN_TALKBACK = 2;
  private static final int COLUMN_VOICEOVER = 3;

  /**
   * One row per gesture key, in {@code TalkBackGesture} enum order: {preference key,
   * Harold Hybrid value, TalkBack Familiar value, VoiceOver Familiar value}. Values are
   * the {@code shortcut_value_*} action-key strings the mapping resolves.
   */
  private static final int[][] PRESET_TABLE = {
    {R.string.pref_shortcut_up_key, R.string.shortcut_value_selected_setting_previous_action, R.string.shortcut_value_selected_setting_previous_action, R.string.shortcut_value_selected_setting_previous_action},
    {R.string.pref_shortcut_down_key, R.string.shortcut_value_selected_setting_next_action, R.string.shortcut_value_selected_setting_next_action, R.string.shortcut_value_selected_setting_next_action},
    {R.string.pref_shortcut_left_key, R.string.shortcut_value_previous, R.string.shortcut_value_previous, R.string.shortcut_value_previous},
    {R.string.pref_shortcut_right_key, R.string.shortcut_value_next, R.string.shortcut_value_next, R.string.shortcut_value_next},
    {R.string.pref_shortcut_up_and_down_key, R.string.shortcut_value_select_previous_setting, R.string.shortcut_value_select_previous_setting, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_down_and_up_key, R.string.shortcut_value_select_next_setting, R.string.shortcut_value_select_next_setting, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_left_and_right_key, R.string.shortcut_value_scroll_back, R.string.shortcut_value_scroll_back, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_right_and_left_key, R.string.shortcut_value_scroll_forward, R.string.shortcut_value_scroll_forward, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_up_and_left_key, R.string.shortcut_value_home, R.string.shortcut_value_home, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_up_and_right_key, R.string.shortcut_value_talkback_breakout, R.string.shortcut_value_talkback_breakout, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_down_and_left_key, R.string.shortcut_value_back, R.string.shortcut_value_back, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_down_and_right_key, R.string.shortcut_value_talkback_breakout, R.string.shortcut_value_talkback_breakout, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_right_and_down_key, R.string.shortcut_value_notifications, R.string.shortcut_value_notifications, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_right_and_up_key, R.string.shortcut_value_voice_commands, R.string.shortcut_value_voice_commands, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_left_and_down_key, R.string.shortcut_value_screen_search, R.string.shortcut_value_screen_search, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_left_and_up_key, R.string.shortcut_value_overview, R.string.shortcut_value_overview, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_1finger_2tap_key, R.string.shortcut_value_action_setting_activate_current_action, R.string.shortcut_value_action_setting_activate_current_action, R.string.shortcut_value_action_setting_activate_current_action},
    {R.string.pref_shortcut_1finger_2tap_hold_key, R.string.shortcut_value_perform_long_click_action, R.string.shortcut_value_perform_long_click_action, R.string.shortcut_value_perform_long_click_action},
    {R.string.pref_shortcut_2finger_1tap_key, R.string.shortcut_value_pause_or_resume_feedback, R.string.shortcut_value_pause_or_resume_feedback, R.string.shortcut_value_pause_or_resume_feedback},
    {R.string.pref_shortcut_2finger_1tap_hold_key, R.string.shortcut_long_press_talkback_exit, R.string.shortcut_long_press_talkback_exit, R.string.shortcut_long_press_talkback_exit},
    {R.string.pref_shortcut_2finger_2tap_key, R.string.shortcut_value_magic_tap, R.string.shortcut_value_media_control_or_voice_input, R.string.shortcut_value_magic_tap},
    {R.string.pref_shortcut_2finger_3tap_key, R.string.shortcut_value_screen_search, R.string.shortcut_value_read_from_current, R.string.shortcut_value_screen_search},
    {R.string.pref_shortcut_2finger_4tap_key, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_3finger_1tap_key, R.string.shortcut_value_where_am_i, R.string.shortcut_value_where_am_i, R.string.shortcut_value_where_am_i},
    {R.string.pref_shortcut_3finger_2tap_key, R.string.shortcut_value_toggle_speech, R.string.shortcut_value_toggle_speech, R.string.shortcut_value_toggle_speech},
    {R.string.pref_shortcut_3finger_3tap_key, R.string.shortcut_value_show_hide_screen, R.string.shortcut_value_show_hide_screen, R.string.shortcut_value_show_hide_screen},
    {R.string.pref_shortcut_3finger_3tap_hold_key, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_3finger_4tap_key, R.string.shortcut_value_copy_last_spoken_phrase, R.string.shortcut_value_unassigned, R.string.shortcut_value_copy_last_spoken_phrase},
    {R.string.pref_shortcut_4finger_1tap_key, R.string.shortcut_value_first_in_screen, R.string.shortcut_value_practice_gestures, R.string.shortcut_value_first_in_screen},
    {R.string.pref_shortcut_4finger_1tap_top_key, R.string.shortcut_value_first_in_screen, R.string.shortcut_value_practice_gestures, R.string.shortcut_value_first_in_screen},
    {R.string.pref_shortcut_4finger_1tap_bottom_key, R.string.shortcut_value_last_in_screen, R.string.shortcut_value_practice_gestures, R.string.shortcut_value_last_in_screen},
    {R.string.pref_shortcut_4finger_2tap_key, R.string.shortcut_value_practice_gestures, R.string.shortcut_value_tutorial, R.string.shortcut_value_practice_gestures},
    {R.string.pref_shortcut_4finger_3tap_key, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_2finger_swipe_up_key, R.string.shortcut_value_read_from_top, R.string.shortcut_value_scroll_up, R.string.shortcut_value_read_from_top},
    {R.string.pref_shortcut_2finger_swipe_down_key, R.string.shortcut_value_read_from_current, R.string.shortcut_value_scroll_down, R.string.shortcut_value_read_from_current},
    {R.string.pref_shortcut_2finger_swipe_left_key, R.string.shortcut_value_scroll_left, R.string.shortcut_value_scroll_left, R.string.shortcut_value_prev_container},
    {R.string.pref_shortcut_2finger_swipe_right_key, R.string.shortcut_value_scroll_right, R.string.shortcut_value_scroll_right, R.string.shortcut_value_next_container},
    {R.string.pref_shortcut_3finger_swipe_up_key, R.string.shortcut_value_scroll_forward, R.string.shortcut_value_select_previous_setting, R.string.shortcut_value_scroll_forward},
    {R.string.pref_shortcut_3finger_swipe_down_key, R.string.shortcut_value_scroll_back, R.string.shortcut_value_select_next_setting, R.string.shortcut_value_scroll_back},
    {R.string.pref_shortcut_3finger_swipe_left_key, R.string.shortcut_value_scroll_forward, R.string.shortcut_value_select_previous_setting, R.string.shortcut_value_scroll_forward},
    {R.string.pref_shortcut_3finger_swipe_right_key, R.string.shortcut_value_scroll_back, R.string.shortcut_value_select_next_setting, R.string.shortcut_value_scroll_back},
    {R.string.pref_shortcut_4finger_swipe_up_key, R.string.shortcut_value_previous_window, R.string.shortcut_value_previous_window, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_4finger_swipe_down_key, R.string.shortcut_value_next_window, R.string.shortcut_value_next_window, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_4finger_swipe_left_key, R.string.shortcut_value_prev_container, R.string.shortcut_value_prev_container, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_4finger_swipe_right_key, R.string.shortcut_value_next_container, R.string.shortcut_value_next_container, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_2finger_2tap_hold_key, R.string.shortcut_value_label_focused_item, R.string.shortcut_value_start_selection_mode, R.string.shortcut_value_label_focused_item},
    {R.string.pref_shortcut_3finger_1tap_hold_key, R.string.shortcut_value_talkback_breakout, R.string.shortcut_value_screen_search, R.string.shortcut_value_talkback_breakout},
    {R.string.pref_shortcut_3finger_2tap_hold_key, R.string.shortcut_value_unassigned, R.string.shortcut_value_cut, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_4finger_2tap_hold_key, R.string.shortcut_value_pass_through_next_gesture, R.string.shortcut_value_pass_through_next_gesture, R.string.shortcut_value_pass_through_next_gesture},
    {R.string.pref_shortcut_2finger_3tap_hold_key, R.string.shortcut_value_unassigned, R.string.shortcut_value_toggle_voice_feedback, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_fingerprint_up_key, R.string.shortcut_value_select_previous_setting, R.string.shortcut_value_select_previous_setting, R.string.shortcut_value_select_previous_setting},
    {R.string.pref_shortcut_fingerprint_down_key, R.string.shortcut_value_select_next_setting, R.string.shortcut_value_select_next_setting, R.string.shortcut_value_select_next_setting},
    {R.string.pref_shortcut_fingerprint_left_key, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned},
    {R.string.pref_shortcut_fingerprint_right_key, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned, R.string.shortcut_value_unassigned},
  };

  /** The Back-mode value each preset stamps, by column (Hybrid/ VoiceOver: Scrub). */
  private static final int[] BACK_MODE_VALUE_RES_IDS = {
    R.string.pref_harold_back_mode_value_scrub,
    R.string.pref_harold_back_mode_value_angle,
    R.string.pref_harold_back_mode_value_scrub,
  };

  private GesturePresetManager() {}

  /**
   * Applies the named preset in full. An unrecognized or "custom" value records only
   * the preset key itself: Custom is a detected state, not an applicable map.
   */
  public static void applyPreset(Context context, SharedPreferences prefs, String presetValue) {
    int column = columnForPreset(context, presetValue);
    SharedPreferences.Editor editor = prefs.edit();
    if (column >= 0) {
      for (int[] row : PRESET_TABLE) {
        String key = context.getString(row[0]);
        String action = context.getString(row[column]);
        for (int gestureSet = 0; gestureSet < NUMBER_OF_GESTURE_SETS; gestureSet++) {
          editor.putString(
              GestureShortcutMapping.getPrefKeyWithGestureSet(key, gestureSet), action);
        }
      }
      editor.putString(
          context.getString(R.string.pref_harold_back_mode_key),
          context.getString(BACK_MODE_VALUE_RES_IDS[column - COLUMN_HYBRID]));
    }
    editor.putString(context.getString(R.string.pref_harold_gesture_preset_key), presetValue);
    editor.apply();
  }

  /**
   * HAROLD (1.8, VO-1 as amended by D-40): one-shot table migration for installs whose
   * recorded preset is VoiceOver Familiar. Through 1.7 the VoiceOver column equalled
   * the Hybrid column (flag M-1), so a VoiceOver user's stored assignments hold the old
   * shared-table values — which the unchanged Hybrid column still names, row for row.
   * For every row whose effective value (stored value, or the Hybrid default when
   * unwritten, exactly as {@link #matchesPreset} reads it) still equals that old
   * shared-table value, this queues the row's VoiceOver value into the caller's editor,
   * for both gesture sets. A live value that differs from the old shared table is a
   * deliberate override and is preserved verbatim (D-40 item 5) — with one exception:
   * the two set-0 three-finger swipe values the inherited update ladder rewrites on
   * every update (AUDIT-D41 section 6) are the ladder's writes, not a user choice, and
   * are treated as the old-table values they replaced. The Back-mode preference is not
   * touched: it is the user's independent setting (D-40 item 2), and a recorded
   * VoiceOver choice already carries its Scrub stamp from the original application of
   * the preset. This method does not commit the editor.
   *
   * @return true if the recorded preset is VoiceOver Familiar (whether or not any row
   *     needed a write); false if it names any other preset, in which case nothing is
   *     queued.
   */
  public static boolean migrateVoiceOverAssignments(
      Context context, SharedPreferences prefs, SharedPreferences.Editor editor) {
    String recorded =
        prefs.getString(
            context.getString(R.string.pref_harold_gesture_preset_key),
            context.getString(R.string.pref_harold_gesture_preset_value_hybrid));
    if (!TextUtils.equals(
        recorded, context.getString(R.string.pref_harold_gesture_preset_value_voiceover))) {
      return false;
    }
    for (int[] row : PRESET_TABLE) {
      String key = context.getString(row[0]);
      // The old shared-table value is the Hybrid column's: the pre-1.8 VoiceOver
      // column equalled it in every row, and this batch leaves the column unchanged.
      String oldSharedValue = context.getString(row[COLUMN_HYBRID]);
      String voiceOverValue = context.getString(row[COLUMN_VOICEOVER]);
      for (int gestureSet = 0; gestureSet < NUMBER_OF_GESTURE_SETS; gestureSet++) {
        String setKey = GestureShortcutMapping.getPrefKeyWithGestureSet(key, gestureSet);
        String effective = prefs.getString(setKey, oldSharedValue);
        if (TextUtils.equals(effective, voiceOverValue)) {
          continue;
        }
        if (TextUtils.equals(effective, oldSharedValue)
            || isLadderRewrittenSelectorValue(context, row[0], gestureSet, effective)) {
          editor.putString(setKey, voiceOverValue);
        }
        // Any other value is a deliberate override: preserved (no write queued).
      }
    }
    return true;
  }

  /**
   * Whether {@code effective} is one of the two values the inherited update ladder's
   * selector reset writes over the three-finger swipe rows on every update ({@code
   * SelectorController.assignSelectorShortcuts}, gated at previousVersion &lt; 60111894
   * in {@code TalkBackUpdateHelper.checkUpdate}, so it fires on every Harold update and
   * commits before the Harold migration blocks run). The writes land on the raw
   * (gesture-set-0) keys only. They are upstream's defaults — which happen to be the
   * TalkBack column's values for these rows — never a Harold user's choice, so the
   * migration treats them as the old shared-table values they overwrote.
   */
  private static boolean isLadderRewrittenSelectorValue(
      Context context, @StringRes int keyResId, int gestureSet, String effective) {
    if (gestureSet != 0) {
      return false;
    }
    if (keyResId == R.string.pref_shortcut_3finger_swipe_up_key) {
      return TextUtils.equals(
          effective, context.getString(R.string.shortcut_value_select_previous_setting));
    }
    if (keyResId == R.string.pref_shortcut_3finger_swipe_down_key) {
      return TextUtils.equals(
          effective, context.getString(R.string.shortcut_value_select_next_setting));
    }
    return false;
  }

  /**
   * Detects which preset the current assignments match exactly, comparing the
   * effective value (stored value, or the Hybrid resource default when unwritten) of
   * every table key in both gesture sets. Returns the "custom" value when nothing
   * matches exactly. The Back-mode preference is not part of preset identity (D-40):
   * a preset stamps it when applied, but afterwards it is the user's independent
   * setting, and changing it does not dissolve the match.
   *
   * <p>Through 1.7 the Hybrid and VoiceOver columns were identical (flag M-1), so a
   * shared-table match kept whichever of the two the recorded key named. Since 1.8
   * (batch VO-1) the columns genuinely differ, so each is tested on its own and the
   * recorded key plays no part in detection.
   */
  public static String detectPreset(Context context, SharedPreferences prefs) {
    if (matchesPreset(context, prefs, COLUMN_TALKBACK)) {
      return context.getString(R.string.pref_harold_gesture_preset_value_talkback);
    }
    if (matchesPreset(context, prefs, COLUMN_VOICEOVER)) {
      return context.getString(R.string.pref_harold_gesture_preset_value_voiceover);
    }
    if (matchesPreset(context, prefs, COLUMN_HYBRID)) {
      return context.getString(R.string.pref_harold_gesture_preset_value_hybrid);
    }
    return context.getString(R.string.pref_harold_gesture_preset_value_custom);
  }

  /**
   * HAROLD (D-40): whether the current assignments match the named preset's table
   * exactly — the test the picker uses to tell a preset running with the user's own
   * overrides (any value differing from the table) from the pure preset. Back-mode is
   * excluded, per {@link #detectPreset}: it is a free user setting once a preset has
   * been applied, not part of preset identity. Returns false for "custom" or an
   * unrecognized value: Custom has no table to match.
   */
  public static boolean assignmentsMatchPreset(
      Context context, SharedPreferences prefs, String presetValue) {
    int column = columnForPreset(context, presetValue);
    return column >= 0 && matchesPreset(context, prefs, column);
  }

  /**
   * HAROLD (D-40): the action the named preset's table assigns to the given
   * preference key, or null when the key is not a preset-table row. A "custom" or
   * unrecognized preset value has no column of its own; the Hybrid column answers
   * for it — the recovery basis the update repair restores from, exact for the
   * selector-clobbered rows because the Hybrid and VoiceOver columns carry the
   * same scroll values there.
   */
  @Nullable
  public static String getPresetActionForPrefKey(
      Context context, String presetValue, String prefKey) {
    int column = columnForPreset(context, presetValue);
    if (column < 0) {
      column = COLUMN_HYBRID;
    }
    for (int[] row : PRESET_TABLE) {
      if (TextUtils.equals(context.getString(row[0]), prefKey)) {
        return context.getString(row[column]);
      }
    }
    return null;
  }

  private static boolean matchesPreset(Context context, SharedPreferences prefs, int column) {
    for (int[] row : PRESET_TABLE) {
      String key = context.getString(row[0]);
      String expected = context.getString(row[column]);
      // The mapping's own fallback for an unwritten key is the resource default,
      // which is the Hybrid value (donottranslate.xml holds the Hybrid defaults).
      String hybridDefault = context.getString(row[COLUMN_HYBRID]);
      for (int gestureSet = 0; gestureSet < NUMBER_OF_GESTURE_SETS; gestureSet++) {
        String effective =
            prefs.getString(
                GestureShortcutMapping.getPrefKeyWithGestureSet(key, gestureSet),
                hybridDefault);
        if (!TextUtils.equals(effective, expected)) {
          return false;
        }
      }
    }
    return true;
  }

  /** Returns the preset's display name (the picker entry text) for a preset value. */
  public static String getPresetName(Context context, String presetValue) {
    return context.getString(nameResId(context, presetValue));
  }

  /** Returns the preset's description (the picker row's summary) for a preset value. */
  public static String getPresetSummary(Context context, String presetValue) {
    return context.getString(summaryResId(context, presetValue));
  }

  @StringRes
  private static int nameResId(Context context, String presetValue) {
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_talkback))) {
      return R.string.title_harold_gesture_preset_talkback;
    }
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_voiceover))) {
      return R.string.title_harold_gesture_preset_voiceover;
    }
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_custom))) {
      return R.string.title_harold_gesture_preset_custom;
    }
    return R.string.title_harold_gesture_preset_hybrid;
  }

  @StringRes
  private static int summaryResId(Context context, String presetValue) {
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_talkback))) {
      return R.string.summary_harold_gesture_preset_talkback;
    }
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_voiceover))) {
      return R.string.summary_harold_gesture_preset_voiceover;
    }
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_custom))) {
      return R.string.summary_harold_gesture_preset_custom;
    }
    return R.string.summary_harold_gesture_preset_hybrid;
  }

  /** Returns the table column for a preset value, or -1 for custom/unrecognized. */
  private static int columnForPreset(Context context, String presetValue) {
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_talkback))) {
      return COLUMN_TALKBACK;
    }
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_voiceover))) {
      return COLUMN_VOICEOVER;
    }
    if (TextUtils.equals(
        presetValue, context.getString(R.string.pref_harold_gesture_preset_value_hybrid))) {
      return COLUMN_HYBRID;
    }
    return -1;
  }
}
