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
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.os.Bundle;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.utils.SharedPreferencesUtils;

/**
 * HAROLD (layer 4, Batch K): the Audio settings page (decision 17; plan section 4.7),
 * built to the photographed VoiceOver Audio page (reference photo 17): the "Harold
 * Sounds & Haptics" row into the base Sound and Vibration page, the Audio Ducking
 * list, and the stored Auto-select Speaker in Call switch.
 *
 * <p>The Audio Ducking list is the plan's ADAPT binding to the base audio-focus
 * preference ({@code pref_use_audio_focus}) — the base's only ducking engine, whose
 * behavior is the photographed default: other audio is lowered while Harold speaks.
 * The list itself stores a Harold value ("when_speaking" / "never"); this fragment
 * keeps the two in step in both directions, using the same {@link
 * SharedPreferencesUtils} accessors the selector's Audio Ducking step uses to toggle
 * the same preference, so this page, the Sounds & Haptics page's switch, and the
 * selector step never disagree. The value set is the two-value collapse of the
 * base's on/off engine; no "Always" value is offered, because the base has no
 * duck-when-not-speaking behavior for it to select.
 */
public class AudioSettingsFragment extends TalkbackBaseFragment {

  public AudioSettingsFragment() {
    super(R.xml.audio_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(R.string.title_harold_audio);
  }

  @Override
  public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
    super.onCreatePreferences(savedInstanceState, rootKey);
    wireAudioDuckingList();
    syncAudioDuckingList();
  }

  @Override
  public void onResume() {
    super.onResume();
    // The audio-focus preference may have changed elsewhere (the Sounds & Haptics
    // page's switch, or the Audio Ducking selector step) while this page was away.
    syncAudioDuckingList();
  }

  /** Writes the base audio-focus preference whenever the ducking list changes. */
  private void wireAudioDuckingList() {
    Preference preference = findPreferenceByResId(R.string.pref_harold_audio_ducking_key);
    if (!(preference instanceof ListPreference)) {
      return;
    }
    ((ListPreference) preference)
        .setOnPreferenceChangeListener(
            (pref, newValue) -> {
              Context context = getContext();
              if (context != null && newValue instanceof String) {
                Resources res = context.getResources();
                SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
                SharedPreferencesUtils.putBooleanPref(
                    prefs,
                    res,
                    R.string.pref_use_audio_focus_key,
                    res.getString(R.string.pref_harold_audio_ducking_value_when_speaking)
                        .equals(newValue));
              }
              return true;
            });
  }

  /** Shows the base audio-focus preference's current state on the ducking list. */
  private void syncAudioDuckingList() {
    Preference preference = findPreferenceByResId(R.string.pref_harold_audio_ducking_key);
    Context context = getContext();
    if (!(preference instanceof ListPreference) || context == null) {
      return;
    }
    Resources res = context.getResources();
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    boolean duckingOn =
        SharedPreferencesUtils.getBooleanPref(
            prefs, res, R.string.pref_use_audio_focus_key, R.bool.pref_use_audio_focus_default);
    ((ListPreference) preference)
        .setValue(
            res.getString(
                duckingOn
                    ? R.string.pref_harold_audio_ducking_value_when_speaking
                    : R.string.pref_harold_audio_ducking_value_never));
  }
}
