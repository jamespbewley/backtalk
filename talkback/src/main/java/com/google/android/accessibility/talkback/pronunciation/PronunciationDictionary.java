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

import android.content.Context;
import android.content.SharedPreferences;
import android.text.SpannableStringBuilder;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.utils.SharedPreferencesUtils;
import com.google.android.accessibility.utils.output.SpeechTextTransformer;
import com.google.android.libraries.accessibility.utils.log.LogUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Harold's pronunciation dictionary (layer 3): user-editable word &rarr; spoken-respelling
 * pairs, applied to every utterance at the speech choke point so Harold pronounces names,
 * brands, and local words the user's way.
 *
 * <p>This class is the {@link SpeechTextTransformer} installed on the speech controller by
 * {@code TalkBackService}. The substitution is speech-only: it rewrites a copy of the composed
 * utterance text on its way to the TTS engine and never touches node text, displayed text, or
 * accessibility events.
 *
 * <p>Matching rules (fixed by the layer-3 design):
 *
 * <ul>
 *   <li>Whole word only: a match must not be preceded or followed by a letter, a digit, or an
 *       underscore, so "Bata" never fires inside "BataLink" but does fire in "Bata Link" and
 *       "Bata's".
 *   <li>Case-insensitive: "bata", "Bata", and "BATA" all match the same entry.
 *   <li>The replacement is the respelling exactly as the user typed it; it is not re-scanned,
 *       so entries can never chain or loop (A &rarr; B, B &rarr; A is safe).
 *   <li>When several entries could match at one position, the longest word wins.
 * </ul>
 *
 * <p>Storage is a single JSON string in the default SharedPreferences, written only by the
 * settings UI (through {@link #saveEntries}); the speech path never writes. Until the user
 * edits anything, the dictionary is the one seeded entry James specified: "Bata" pronounced
 * "beta". The seed is a read-time default, not persisted data, so deleting it in settings is
 * a normal edit that persists the (then possibly empty) list and the seed stays deleted.
 *
 * <p>Performance: entries are compiled once into an immutable snapshot (one {@link Pattern}
 * plus a lookup map) and recompiled only when the preferences change. Per utterance, {@link
 * #transform} costs one regex scan; utterances with no match are returned untouched, with no
 * allocation.
 */
public final class PronunciationDictionary implements SpeechTextTransformer {

  private static final String TAG = "PronunciationDictionary";

  /** The one seeded default entry, specified by James: Bata, spelled B-A-T-A... */
  public static final String DEFAULT_WORD = "Bata";

  /** ...pronounced "beta", as in beta software. */
  public static final String DEFAULT_PRONUNCIATION = "beta";

  private static final String JSON_WORD = "word";
  private static final String JSON_PRONUNCIATION = "pronunciation";

  /** One dictionary entry: a word, and the respelling Harold should speak instead of it. */
  public static final class Entry {
    public final String word;
    public final String pronunciation;

    public Entry(String word, String pronunciation) {
      this.word = word;
      this.pronunciation = pronunciation;
    }

    @Override
    public boolean equals(Object other) {
      if (this == other) {
        return true;
      }
      if (!(other instanceof Entry)) {
        return false;
      }
      Entry that = (Entry) other;
      return word.equals(that.word) && pronunciation.equals(that.pronunciation);
    }

    @Override
    public int hashCode() {
      return Objects.hash(word, pronunciation);
    }

    @Override
    public String toString() {
      return word + " -> " + pronunciation;
    }
  }

  /** Immutable compiled view of the dictionary; swapped atomically when preferences change. */
  private static final class Snapshot {
    final boolean enabled;
    final Map<String, String> pronunciationsByLowercaseWord;
    final @Nullable Pattern pattern;

    Snapshot(
        boolean enabled, Map<String, String> pronunciationsByLowercaseWord, Pattern pattern) {
      this.enabled = enabled;
      this.pronunciationsByLowercaseWord = pronunciationsByLowercaseWord;
      this.pattern = pattern;
    }
  }

  private final Context context;
  private final SharedPreferences prefs;

  // SharedPreferences keeps only a weak reference to listeners, so the listener must be held
  // strongly for as long as this dictionary lives. TalkBackService holds the dictionary in a
  // field for the life of the service, which keeps the whole chain alive.
  private final SharedPreferences.OnSharedPreferenceChangeListener preferenceChangeListener;

  private volatile Snapshot snapshot;

  public PronunciationDictionary(Context context) {
    this.context = context.getApplicationContext();
    this.prefs = SharedPreferencesUtils.getSharedPreferences(this.context);
    this.snapshot = loadSnapshot();
    this.preferenceChangeListener =
        (sharedPreferences, key) -> {
          if (key == null || isDictionaryKey(key)) {
            snapshot = loadSnapshot();
          }
        };
    prefs.registerOnSharedPreferenceChangeListener(preferenceChangeListener);
  }

  private boolean isDictionaryKey(String key) {
    return key.equals(context.getString(R.string.pref_harold_pronunciation_enabled_key))
        || key.equals(context.getString(R.string.pref_harold_pronunciation_entries_key));
  }

  @Override
  public CharSequence transform(CharSequence text) {
    Snapshot current = snapshot;
    if (!current.enabled || current.pattern == null || text.length() == 0) {
      return text;
    }
    Matcher matcher = current.pattern.matcher(text);
    if (!matcher.find()) {
      // Fast path: the overwhelming majority of utterances contain no dictionary word.
      return text;
    }
    // Collect every match against the original text first, then rewrite back to front so
    // earlier offsets stay valid while the builder's length changes.
    List<Integer> starts = new ArrayList<>();
    List<Integer> ends = new ArrayList<>();
    List<String> replacements = new ArrayList<>();
    do {
      String pronunciation =
          current.pronunciationsByLowercaseWord.get(
              matcher.group(1).toLowerCase(Locale.ROOT));
      if (pronunciation != null) {
        starts.add(matcher.start(1));
        ends.add(matcher.end(1));
        replacements.add(pronunciation);
      }
    } while (matcher.find());
    if (starts.isEmpty()) {
      return text;
    }
    // SpannableStringBuilder.replace adjusts any spans on the utterance (for example TtsSpan)
    // the same way the base's own braille-symbol replacement in SpeechControllerImpl does.
    SpannableStringBuilder result = new SpannableStringBuilder(text);
    for (int i = starts.size() - 1; i >= 0; i--) {
      result.replace(starts.get(i), ends.get(i), replacements.get(i));
    }
    return result;
  }

  private Snapshot loadSnapshot() {
    boolean enabled = isEnabled(context);
    List<Entry> entries = loadEntries(context);
    if (entries.isEmpty()) {
      return new Snapshot(enabled, Collections.emptyMap(), /* pattern= */ null);
    }
    Map<String, String> pronunciationsByLowercaseWord = new LinkedHashMap<>();
    for (Entry entry : entries) {
      pronunciationsByLowercaseWord.put(
          entry.word.toLowerCase(Locale.ROOT), entry.pronunciation);
    }
    List<String> words = new ArrayList<>(pronunciationsByLowercaseWord.keySet());
    // Longest first, so at any position the longest dictionary word wins the alternation;
    // alphabetical as a tie-break keeps the compiled pattern deterministic.
    words.sort(
        (first, second) ->
            (first.length() != second.length())
                ? Integer.compare(second.length(), first.length())
                : first.compareTo(second));
    StringBuilder regex = new StringBuilder();
    // Whole-word boundaries that behave predictably for names: no letter, digit, or
    // underscore on either side. (Unlike \b, this is explicit about Unicode letters.)
    regex.append("(?<![\\p{L}\\p{N}_])(");
    for (int i = 0; i < words.size(); i++) {
      if (i > 0) {
        regex.append('|');
      }
      regex.append(Pattern.quote(words.get(i)));
    }
    regex.append(")(?![\\p{L}\\p{N}_])");
    Pattern pattern =
        Pattern.compile(
            regex.toString(),
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    return new Snapshot(enabled, pronunciationsByLowercaseWord, pattern);
  }

  /** Whether the dictionary is switched on (Harold setting; default on). */
  public static boolean isEnabled(Context context) {
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    return SharedPreferencesUtils.getBooleanPref(
        prefs,
        context.getResources(),
        R.string.pref_harold_pronunciation_enabled_key,
        /* defaultValue= */ true);
  }

  /**
   * The stored entries, in the user's order. If the user has never saved anything, this is
   * the seeded default list (the single Bata entry); the seed is not written to storage, so
   * the first save of any kind — including deleting the seed — replaces it permanently.
   */
  public static List<Entry> loadEntries(Context context) {
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    String entriesKey = context.getString(R.string.pref_harold_pronunciation_entries_key);
    if (!prefs.contains(entriesKey)) {
      List<Entry> seed = new ArrayList<>();
      seed.add(new Entry(DEFAULT_WORD, DEFAULT_PRONUNCIATION));
      return seed;
    }
    String json = prefs.getString(entriesKey, null);
    if (json == null) {
      return new ArrayList<>();
    }
    List<Entry> entries = new ArrayList<>();
    try {
      JSONArray array = new JSONArray(json);
      for (int i = 0; i < array.length(); i++) {
        JSONObject object = array.optJSONObject(i);
        if (object == null) {
          continue;
        }
        entries.add(
            new Entry(
                object.optString(JSON_WORD, ""), object.optString(JSON_PRONUNCIATION, "")));
      }
    } catch (JSONException e) {
      // Stored data is corrupt (nothing in Harold writes it except saveEntries, which always
      // writes well-formed JSON). Read as empty rather than resurrecting the seed over the
      // user's dictionary; the next save rewrites the value cleanly.
      LogUtils.e(TAG, "Pronunciation dictionary is unreadable; treating it as empty.");
      return new ArrayList<>();
    }
    return normalize(entries);
  }

  /**
   * Persists the full entry list, replacing whatever was stored. Entries are trimmed; empty
   * words or pronunciations are dropped; when a word appears more than once (compared
   * case-insensitively) the last occurrence wins.
   */
  public static void saveEntries(Context context, List<Entry> entries) {
    List<Entry> normalized = normalize(entries);
    JSONArray array = new JSONArray();
    for (Entry entry : normalized) {
      try {
        JSONObject object = new JSONObject();
        object.put(JSON_WORD, entry.word);
        object.put(JSON_PRONUNCIATION, entry.pronunciation);
        array.put(object);
      } catch (JSONException e) {
        // JSONObject.put with String values does not throw in practice; skip the entry rather
        // than fail the whole save if it ever does.
        LogUtils.e(TAG, "Skipping a pronunciation entry that could not be encoded.");
      }
    }
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    SharedPreferencesUtils.putStringPref(
        prefs,
        context.getResources(),
        R.string.pref_harold_pronunciation_entries_key,
        array.toString());
  }

  /** Trims, drops empties, and de-duplicates by lowercase word (last occurrence wins). */
  private static List<Entry> normalize(List<Entry> entries) {
    LinkedHashMap<String, Entry> byLowercaseWord = new LinkedHashMap<>();
    for (Entry entry : entries) {
      if (entry == null) {
        continue;
      }
      String word = entry.word.trim();
      String pronunciation = entry.pronunciation.trim();
      if (word.isEmpty() || pronunciation.isEmpty()) {
        continue;
      }
      String key = word.toLowerCase(Locale.ROOT);
      // remove + put: the surviving entry takes the position of its last occurrence.
      byLowercaseWord.remove(key);
      byLowercaseWord.put(key, new Entry(word, pronunciation));
    }
    return new ArrayList<>(byLowercaseWord.values());
  }
}
