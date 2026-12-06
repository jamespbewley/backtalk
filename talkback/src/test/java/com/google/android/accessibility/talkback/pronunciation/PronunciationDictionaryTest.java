/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.google.android.accessibility.talkback.pronunciation;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertSame;

import android.content.Context;
import android.content.SharedPreferences;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.pronunciation.PronunciationDictionary.Entry;
import com.google.android.accessibility.utils.SharedPreferencesUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

/**
 * Tests for the rebuilt (2.2) pronunciation dictionary. The load-bearing cases are the ones
 * the 1.x implementation failed on device: hostile stored data must never throw, and the
 * Bata &rarr; beta seed must fire exactly on whole words.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PronunciationDictionaryTest {

  private Context context;
  private SharedPreferences prefs;
  private String entriesKey;
  private String enabledKey;

  @Before
  public void setUp() {
    context = RuntimeEnvironment.getApplication();
    prefs = SharedPreferencesUtils.getSharedPreferences(context);
    prefs.edit().clear().commit();
    entriesKey = context.getString(R.string.pref_harold_pronunciation_entries_key);
    enabledKey = context.getString(R.string.pref_harold_pronunciation_enabled_key);
  }

  private PronunciationDictionary newDictionary() {
    return new PronunciationDictionary(context);
  }

  private String speak(PronunciationDictionary dictionary, String text) {
    return dictionary.transform(text).toString();
  }

  @Test
  public void seedEntry_bataIsPronouncedBeta() {
    assertThat(speak(newDictionary(), "Take the Bata Link bus"))
        .isEqualTo("Take the beta Link bus");
  }

  @Test
  public void wholeWordOnly_noFireInsideLongerToken() {
    PronunciationDictionary dictionary = newDictionary();
    assertThat(speak(dictionary, "BataLink")).isEqualTo("BataLink");
    assertThat(speak(dictionary, "my_Bata")).isEqualTo("my_Bata");
    assertThat(speak(dictionary, "Bata2")).isEqualTo("Bata2");
  }

  @Test
  public void wholeWord_firesBeforeApostropheAndPunctuation() {
    PronunciationDictionary dictionary = newDictionary();
    assertThat(speak(dictionary, "Bata's bus")).isEqualTo("beta's bus");
    assertThat(speak(dictionary, "the Bata, again")).isEqualTo("the beta, again");
  }

  @Test
  public void caseInsensitive_allCasingsFire() {
    PronunciationDictionary dictionary = newDictionary();
    assertThat(speak(dictionary, "bata")).isEqualTo("beta");
    assertThat(speak(dictionary, "BATA")).isEqualTo("beta");
    assertThat(speak(dictionary, "BaTa")).isEqualTo("beta");
  }

  @Test
  public void noMatch_returnsTheSameObjectUntouched() {
    CharSequence text = "Nothing to rewrite here";
    assertSame(text, newDictionary().transform(text));
  }

  @Test
  public void emptyText_passesThrough() {
    assertThat(speak(newDictionary(), "")).isEqualTo("");
  }

  @Test
  public void disabled_dictionaryDoesNotFire() {
    prefs.edit().putBoolean(enabledKey, false).commit();
    assertThat(speak(newDictionary(), "Bata")).isEqualTo("Bata");
  }

  @Test
  public void savedEntries_replaceTheSeed() {
    PronunciationDictionary.saveEntries(
        context, Arrays.asList(new Entry("Katie", "Kaytee")));
    PronunciationDictionary dictionary = newDictionary();
    assertThat(speak(dictionary, "Katie and Bata")).isEqualTo("Kaytee and Bata");
  }

  @Test
  public void deletingTheSeed_persistsAcrossInstances() {
    PronunciationDictionary.saveEntries(context, new ArrayList<>());
    assertThat(speak(newDictionary(), "Bata")).isEqualTo("Bata");
    assertThat(PronunciationDictionary.loadEntries(context)).isEmpty();
  }

  @Test
  public void replacementIsNotRescanned_noChaining() {
    PronunciationDictionary.saveEntries(
        context, Arrays.asList(new Entry("Alpha", "Beta"), new Entry("Beta", "Gamma")));
    assertThat(speak(newDictionary(), "Alpha")).isEqualTo("Beta");
  }

  @Test
  public void multipleMatches_allReplacedWithCorrectOffsets() {
    assertThat(speak(newDictionary(), "Bata and Bata")).isEqualTo("beta and beta");
  }

  @Test
  public void multiWordEntry_isDroppedAtSave() {
    PronunciationDictionary.saveEntries(
        context, Arrays.asList(new Entry("Bata Link", "beta link")));
    assertThat(PronunciationDictionary.loadEntries(context)).isEmpty();
  }

  @Test
  public void corruptJson_doesNotThrow_andSpeaksStock() {
    prefs.edit().putString(entriesKey, "not json{{{").commit();
    PronunciationDictionary dictionary = newDictionary();
    assertThat(speak(dictionary, "Bata")).isEqualTo("Bata");
    assertThat(PronunciationDictionary.loadEntries(context)).isEmpty();
  }

  @Test
  public void wrongTypeStoredValues_doNotThrow() {
    // A Boolean where the entries JSON belongs, a String where the switch belongs:
    // the 1.x failure family — typed getters would throw ClassCastException here.
    prefs.edit().putBoolean(entriesKey, true).commit();
    prefs.edit().putString(enabledKey, "yes").commit();
    PronunciationDictionary dictionary = newDictionary();
    assertThat(speak(dictionary, "Bata")).isEqualTo("Bata");
    assertThat(PronunciationDictionary.isEnabled(context)).isTrue();
  }

  @Test
  public void liveEdit_appliesWithoutRecreatingTheDictionary() {
    PronunciationDictionary dictionary = newDictionary();
    assertThat(speak(dictionary, "Bata")).isEqualTo("beta");
    PronunciationDictionary.saveEntries(
        context, Arrays.asList(new Entry("Harold", "Hair-old")));
    assertThat(speak(dictionary, "Harold and Bata")).isEqualTo("Hair-old and Bata");
  }

  @Test
  public void loadEntries_seedByDefault() {
    List<Entry> entries = PronunciationDictionary.loadEntries(context);
    assertThat(entries).containsExactly(new Entry("Bata", "beta"));
  }
}
