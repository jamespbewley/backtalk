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

package com.google.android.accessibility.talkback.preference.base;

import android.content.Context;
import android.os.Bundle;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import com.google.android.accessibility.braille.common.BraillePreferenceUtils;
import com.google.android.accessibility.braille.common.BrailleUserPreferences;
import com.google.android.accessibility.talkback.R;

/**
 * HAROLD (layer 4, Batch L): the Braille settings page (decision 15; plan section 4.5),
 * built to the photographed VoiceOver Braille page (reference photos 12-13).
 *
 * <p>Storage: the braille stack keeps its preferences in its own device-protected file, and
 * every one of its settings surfaces points its preference manager at that file. This page
 * does the same (in {@link #onCreatePreferences}, before the page is inflated), so the rows
 * bound to module preferences — the Output and Input code lists, Word Wrap, and Braille
 * Alert Messages — write the module's own storage, and nothing on this page duplicates a
 * module preference. Stored Harold rows on this page live in that file too (flag L-2 in
 * BATCH-L-NOTES.md).
 *
 * <p>The Output and Input lists are wired with the module's own setup helper and accessors,
 * exactly as BrailleDisplaySettingsFragment wires them. The Braille Tables row runs the
 * module's preferred-codes setup (which seeds the default table set when none exists) and
 * then shows the live preferred-table count — the value the photographed row displays. The
 * Auto Advance row opens the module's own auto-scroll screen; its summary is the module's
 * current value, read live.
 */
public class BrailleSettingsFragment extends TalkbackBaseFragment {

  public BrailleSettingsFragment() {
    super(R.xml.braille_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(R.string.title_harold_braille);
  }

  @Override
  public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
    // Must precede inflation: the module's own settings fragments set the same
    // name in the same position (e.g. BrailleDisplaySettingsFragment).
    getPreferenceManager()
        .setSharedPreferencesName(BrailleUserPreferences.BRAILLE_SHARED_PREFS_FILENAME);
    super.onCreatePreferences(savedInstanceState, rootKey);
  }

  @Override
  public void onResume() {
    super.onResume();
    // Preferred tables and the active codes may have changed on the module's own
    // surfaces while this page was away; the module re-runs its setup in
    // onResume, and so does this page.
    setupCodeLists();
    setupBrailleTablesRow();
    refreshAutoAdvanceSummary();
  }

  /** Wires the Output and Input lists to the module's code accessors. */
  private void setupCodeLists() {
    Context context = getContext();
    if (context == null) {
      return;
    }
    Preference outputPreference = findPreference(getString(R.string.pref_bd_output_code));
    if (outputPreference instanceof ListPreference) {
      BraillePreferenceUtils.setupLanguageListPreference(
          context,
          (ListPreference) outputPreference,
          BrailleUserPreferences::readCurrentActiveOutputCodeAndCorrect,
          BrailleUserPreferences::writeCurrentActiveOutputCode,
          /* onPreferenceChangeListener= */ null);
    }
    Preference inputPreference = findPreference(getString(R.string.pref_brailleime_translator_code));
    if (inputPreference instanceof ListPreference) {
      BraillePreferenceUtils.setupLanguageListPreference(
          context,
          (ListPreference) inputPreference,
          BrailleUserPreferences::readCurrentActiveInputCodeAndCorrect,
          BrailleUserPreferences::writeCurrentActiveInputCode,
          /* onPreferenceChangeListener= */ null);
    }
  }

  /**
   * Runs the module's preferred-codes setup (which seeds the default table set when none
   * exists), then replaces its summary with the live preferred-table count.
   */
  private void setupBrailleTablesRow() {
    Context context = getContext();
    Preference tablesPreference =
        findPreference(getString(R.string.pref_brailleime_translator_codes_preferred));
    if (context == null || tablesPreference == null) {
      return;
    }
    BraillePreferenceUtils.setupPreferredCodePreference(
        context, tablesPreference, /* onPreferenceChangeListener= */ null);
    tablesPreference.setSummaryProvider(
        preference ->
            String.valueOf(BrailleUserPreferences.readAvailablePreferredCodes(context).size()));
  }

  /** Shows the module's current auto-scroll duration on the Auto Advance row. */
  private void refreshAutoAdvanceSummary() {
    Context context = getContext();
    Preference autoAdvancePreference =
        findPreferenceByResId(R.string.pref_harold_braille_auto_advance_key);
    if (context == null || autoAdvancePreference == null) {
      return;
    }
    int durationMs = BrailleUserPreferences.readAutoScrollDuration(context);
    autoAdvancePreference.setSummary(
        durationMs % 1000 == 0 ? (durationMs / 1000) + "s" : (durationMs / 1000.0) + "s");
  }
}
