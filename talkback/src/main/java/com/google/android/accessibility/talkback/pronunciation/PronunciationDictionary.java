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
import org.checkerframework.checker.nullness.qual.Nullable;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Harold's pronunciation dictionary, rebuilt for the Backtalk base (2.2).
 *
 * <p>User-editable word &rarr; spoken-respelling pairs, applied to every utterance at the
 * speech choke point so Harold pronounces names, brands, and local words the user's way.
 * The substitution is speech-only: it rewrites a copy of the composed utterance text on its
 * way to the TTS engine and never touches node text, displayed text, or accessibility
 * events.
 *
 * <p><b>Why this implementation looks the way it does.</b> The previous implementation (the
 * 1.x layer-3 port) compiled a {@code java.util.regex.Pattern} at service start using a flag
 * Android's regex engine rejects; the exception killed the service before it could speak,
 * and desktop-JVM tests accepted the flag so CI never saw it (that failure took down Harold
 * 1.0, 1.1, 1.4, and 2.1). This rebuild removes every engine-dependent and every
 * startup-critical behaviour:
 *
 * <ul>
 *   <li><b>No regex at all.</b> Matching is a hand-rolled single-pass token scan (see {@link
 *       #transform}). There is nothing for two regex engines to disagree about.
 *   <li><b>Storage reads cannot throw.</b> Preferences are read through {@link
 *       SharedPreferences#getAll()} with {@code instanceof} checks, so a stored value of an
 *       unexpected type (e.g. left by another version) degrades to the default instead of
 *       throwing {@code ClassCastException}.
 *   <li><b>Every entry point fails open on {@code Throwable}.</b> Construction, preference
 *       reloads, and each transform call are guarded; the worst case is always stock
 *       pronunciation, never lost speech.
 *   <li><b>Cheap on the speech path.</b> One pass over the utterance, one map lookup per
 *       word token; utterances with no matching token are returned untouched (the same
 *       object, no allocation).
 * </ul>
 *
 * <p>Matching rules:
 *
 * <ul>
 *   <li>Whole word only: a word token is a maximal run of letters, digits, and underscores.
 *       An entry fires only when a whole token equals it, so "Bata" never fires inside
 *       "BataLink" but does fire in "Bata Link" and "Bata's".
 *   <li>Case-insensitive: "bata", "Bata", and "BATA" all match the same entry.
 *   <li>The replacement is the respelling exactly as the user typed it; it is not
 *       re-scanned, so entries can never chain or loop (A &rarr; B, B &rarr; A is safe).
 *   <li>Entries are single words: an entry whose word contains whitespace is dropped at
 *       save/normalize time, because matching is per token.
 * </ul>
 *
 * <p>Storage is a single JSON string in the default SharedPreferences, written only by the
 * settings UI (through {@link #saveEntries}); the speech path never writes. Until the user
 * edits anything, the dictionary is the one seeded entry James specified: "Bata" pronounced
 * "beta". The seed is a read-time default, not persisted data, so deleting it in settings is
 * a normal edit that persists the (then possibly empty) list and the seed stays deleted.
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

  /** Immutable view of the dictionary; swapped atomically when preferences change. */
  private static final class Snapshot {
    final boolean enabled;
    final Map<String, String> pronunciationsByLowercaseWord;

    Snapshot(boolean enabled, Map<String, String> pronunciationsByLowercaseWord) {
      this.enabled = enabled;
      this.pronunciationsByLowercaseWord = pronunciationsByLowercaseWord;
    }
  }

  /** The snapshot used when anything at all goes wrong during construction: enabled, seed only. */
  private static final Snapshot FALLBACK_SNAPSHOT =
      new Snapshot(
          /* enabled= */ true,
          Collections.singletonMap(
              DEFAULT_WORD.toLowerCase(Locale.ROOT), DEFAULT_PRONUNCIATION));

  private final Context context;
  private final @Nullable SharedPreferences prefs;

  // SharedPreferences keeps only a weak reference to listeners, so the listener must be held
  // strongly for as long as this dictionary lives. TalkBackService holds the dictionary in a
  // field for the life of the service, which keeps the whole chain alive.
  private final @Nullable SharedPreferences.OnSharedPreferenceChangeListener
      preferenceChangeListener;

  private volatile Snapshot snapshot;

  public PronunciationDictionary(Context context) {
    this.context = context.getApplicationContext();
    SharedPreferences loadedPrefs = null;
    Snapshot loadedSnapshot = FALLBACK_SNAPSHOT;
    SharedPreferences.OnSharedPreferenceChangeListener listener = null;
    try {
      loadedPrefs = SharedPreferencesUtils.getSharedPreferences(this.context);
      loadedSnapshot = loadSnapshot(loadedPrefs, this.context);
      final SharedPreferences prefsForListener = loadedPrefs;
      listener =
          (sharedPreferences, key) -> {
            try {
              if (key == null || isDictionaryKey(key)) {
                snapshot = loadSnapshot(prefsForListener, this.context);
              }
            } catch (Throwable t) {
              // Keep the previous snapshot; a bad reload must never break speech.
              LogUtils.e(TAG, t, "Pronunciation dictionary reload failed; keeping previous.");
            }
          };
      loadedPrefs.registerOnSharedPreferenceChangeListener(listener);
    } catch (Throwable t) {
      LogUtils.e(TAG, t, "Pronunciation dictionary failed to load; using the seed entry only.");
      loadedPrefs = null;
      loadedSnapshot = FALLBACK_SNAPSHOT;
      listener = null;
    }
    this.prefs = loadedPrefs;
    this.snapshot = loadedSnapshot;
    this.preferenceChangeListener = listener;
  }

  private boolean isDictionaryKey(String key) {
    try {
      return key.equals(context.getString(R.string.pref_harold_pronunciation_enabled_key))
          || key.equals(context.getString(R.string.pref_harold_pronunciation_entries_key));
    } catch (Throwable t) {
      return false;
    }
  }

  @Override
  public CharSequence transform(CharSequence text) {
    try {
      Snapshot current = snapshot;
      if (!current.enabled || current.pronunciationsByLowercaseWord.isEmpty()
          || text.length() == 0) {
        return text;
      }
      // Single pass: walk word tokens (maximal runs of letters/digits/underscore) and look
      // each one up. No regex, so behaviour is identical on every regex engine — there is
      // no regex engine involved at all.
      List<Integer> starts = null;
      List<Integer> ends = null;
      List<String> replacements = null;
      int length = text.length();
      int i = 0;
      while (i < length) {
        if (!isWordChar(text.charAt(i))) {
          i++;
          continue;
        }
        int start = i;
        while (i < length && isWordChar(text.charAt(i))) {
          i++;
        }
        String token = text.subSequence(start, i).toString();
        String pronunciation =
            current.pronunciationsByLowercaseWord.get(token.toLowerCase(Locale.ROOT));
        if (pronunciation != null) {
          if (starts == null) {
            starts = new ArrayList<>();
            ends = new ArrayList<>();
            replacements = new ArrayList<>();
          }
          starts.add(start);
          ends.add(i);
          replacements.add(pronunciation);
        }
      }
      if (starts == null) {
        // Fast path: no dictionary word in this utterance — return it untouched.
        return text;
      }
      // SpannableStringBuilder.replace adjusts any spans on the utterance (for example
      // TtsSpan) the same way the base's own braille-symbol replacement in
      // SpeechControllerImpl does. Rewrite back to front so earlier offsets stay valid.
      SpannableStringBuilder result = new SpannableStringBuilder(text);
      for (int j = starts.size() - 1; j >= 0; j--) {
        result.replace(starts.get(j), ends.get(j), replacements.get(j));
      }
      return result;
    } catch (Throwable t) {
      // Fail open: stock pronunciation is always better than lost speech.
      LogUtils.e(TAG, t, "Pronunciation transform failed; speaking the original text.");
      return text;
    }
  }

  private static boolean isWordChar(char c) {
    return Character.isLetterOrDigit(c) || c == '_';
  }

  private Snapshot loadSnapshot(SharedPreferences prefs, Context context) {
    boolean enabled = readEnabled(prefs, context);
    List<Entry> entries = readEntries(prefs, context);
    if (entries.isEmpty()) {
      return new Snapshot(enabled, Collections.emptyMap());
    }
    Map<String, String> pronunciationsByLowercaseWord = new LinkedHashMap<>();
    for (Entry entry : entries) {
      pronunciationsByLowercaseWord.put(
          entry.word.toLowerCase(Locale.ROOT), entry.pronunciation);
    }
    return new Snapshot(enabled, Collections.unmodifiableMap(pronunciationsByLowercaseWord));
  }

  /** Whether the dictionary is switched on (Harold setting; default on). Never throws. */
  public static boolean isEnabled(Context context) {
    try {
      SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
      return readEnabled(prefs, context);
    } catch (Throwable t) {
      LogUtils.e(TAG, t, "Could not read the dictionary switch; treating it as on.");
      return true;
    }
  }

  private static boolean readEnabled(SharedPreferences prefs, Context context) {
    String enabledKey = context.getString(R.string.pref_harold_pronunciation_enabled_key);
    Object value = prefs.getAll().get(enabledKey);
    // instanceof, never a typed getter: a value of the wrong type stored by another
    // version must degrade to the default, not throw ClassCastException.
    return (value instanceof Boolean) ? (Boolean) value : true;
  }

  /**
   * The stored entries, in the user's order. If the user has never saved anything, this is
   * the seeded default list (the single Bata entry); the seed is not written to storage, so
   * the first save of any kind — including deleting the seed — replaces it permanently.
   * Never throws.
   */
  public static List<Entry> loadEntries(Context context) {
    try {
      SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
      return readEntries(prefs, context);
    } catch (Throwable t) {
      LogUtils.e(TAG, t, "Could not read the dictionary entries; treating it as the seed.");
      List<Entry> seed = new ArrayList<>();
      seed.add(new Entry(DEFAULT_WORD, DEFAULT_PRONUNCIATION));
      return seed;
    }
  }

  private static List<Entry> readEntries(SharedPreferences prefs, Context context) {
    String entriesKey = context.getString(R.string.pref_harold_pronunciation_entries_key);
    Map<String, ?> all = prefs.getAll();
    if (!all.containsKey(entriesKey)) {
      List<Entry> seed = new ArrayList<>();
      seed.add(new Entry(DEFAULT_WORD, DEFAULT_PRONUNCIATION));
      return seed;
    }
    Object raw = all.get(entriesKey);
    if (!(raw instanceof String)) {
      // Stored by something else, in a shape this build does not own: read as empty rather
      // than throwing or resurrecting the seed over the user's dictionary.
      LogUtils.e(TAG, "Pronunciation entries have an unexpected type; treating as empty.");
      return new ArrayList<>();
    }
    String json = (String) raw;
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
   * words or pronunciations are dropped; entries whose word contains whitespace are dropped
   * (matching is per word token); when a word appears more than once (compared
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
        // JSONObject.put with String values does not throw in practice; skip the entry
        // rather than fail the whole save if it ever does.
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

  /** Trims, drops empties and multi-word entries, de-duplicates by lowercase word (last wins). */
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
      boolean hasWhitespace = false;
      for (int i = 0; i < word.length(); i++) {
        if (Character.isWhitespace(word.charAt(i))) {
          hasWhitespace = true;
          break;
        }
      }
      if (hasWhitespace) {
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
