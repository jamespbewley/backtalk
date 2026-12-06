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
import android.content.Intent;
import android.os.Bundle;
import android.speech.tts.Voice;
import androidx.preference.Preference;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.TalkBackService;
import com.google.android.accessibility.talkback.actor.LanguageActor;
import com.google.android.accessibility.utils.PreferenceSettingsUtils;
import java.util.Locale;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * HAROLD (layer 4, Batch J): the Speech settings page (decision 14; plan section 4.4),
 * built to the photographed VoiceOver Speech page (reference photos 10-11): Primary
 * Voice, Additional Voices ("Add Rotor Voice..."), Pitch Change, Detect Languages, and
 * Pronunciations — the layer-3 pronunciation dictionary's home.
 *
 * <p>Voice management is the plan's ADAPT form: Android keeps voice installation and
 * selection in the system text-to-speech settings, so both voice rows open that surface
 * (the base's own TTS-settings intent). Voices installed there join the set the Voices
 * rotor step cycles, because that set is derived from the installed voices (see {@link
 * LanguageActor}). The Primary Voice row displays the running service's current voice,
 * refreshed whenever the page resumes. An in-app voice picker is possible — {@code
 * SpeechController} exposes {@code getVoices()} and {@code setVoice(Voice)} — but is
 * reserved for a later batch; the study record is in BATCH-J-NOTES.md.
 */
public class SpeechSettingsFragment extends TalkbackBaseFragment {

  public SpeechSettingsFragment() {
    super(R.xml.speech_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(R.string.title_harold_speech);
  }

  @Override
  public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
    super.onCreatePreferences(savedInstanceState, rootKey);
    assignVoiceRowIntents();
    updatePrimaryVoiceRow();
  }

  @Override
  public void onResume() {
    super.onResume();
    // The current voice may have changed in the system text-to-speech settings (or
    // through the Voices rotor step) while this page was away.
    updatePrimaryVoiceRow();
  }

  /**
   * Both voice rows open the system text-to-speech settings — where voices are
   * installed and the primary voice is chosen. Following the base's
   * assignTtsSettingsIntent precedent, the rows hide when no activity can handle the
   * intent.
   */
  private void assignVoiceRowIntents() {
    Context context = getContext();
    if (context == null) {
      return;
    }
    Intent ttsSettingsIntent = new Intent(TalkBackService.INTENT_TTS_SETTINGS);
    boolean canHandle = PreferenceSettingsUtils.canHandleIntent(context, ttsSettingsIntent);
    Preference primaryVoice = findPreferenceByResId(R.string.pref_harold_primary_voice_key);
    if (primaryVoice != null) {
      if (canHandle) {
        primaryVoice.setIntent(ttsSettingsIntent);
      } else {
        primaryVoice.setVisible(false);
      }
    }
    Preference addRotorVoice = findPreferenceByResId(R.string.pref_harold_add_rotor_voice_key);
    if (addRotorVoice != null) {
      if (canHandle) {
        addRotorVoice.setIntent(ttsSettingsIntent);
      } else {
        addRotorVoice.setVisible(false);
      }
    }
  }

  /**
   * Shows the running service's current voice on the Primary Voice row, in the
   * photographed form (voice name, then its language). Fails soft: when Harold is not
   * running, or the speech controller has no voice yet, the row keeps its default
   * title and shows the user-preferred language when one is set.
   */
  private void updatePrimaryVoiceRow() {
    Preference primaryVoice = findPreferenceByResId(R.string.pref_harold_primary_voice_key);
    Context context = getContext();
    if (primaryVoice == null || context == null) {
      return;
    }
    TalkBackService service = TalkBackService.getInstance();
    if (service == null) {
      return;
    }
    try {
      @Nullable Voice voice = service.getSpeechController().getVoice();
      if (voice != null) {
        primaryVoice.setTitle(voice.getName());
        primaryVoice.setSummary(LanguageActor.getLocaleString(context, voice.getLocale()));
        return;
      }
      @Nullable Locale currentLanguage = service.getSpeechLanguage().getCurrentLanguage();
      if (currentLanguage != null) {
        primaryVoice.setTitle(LanguageActor.getLocaleString(context, currentLanguage));
        primaryVoice.setSummary(null);
      }
    } catch (RuntimeException e) {
      // The speech controller throws when it has not been initialized (for example,
      // while the service is shutting down); the row keeps its default display.
    }
  }
}
