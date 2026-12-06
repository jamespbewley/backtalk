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

package com.google.android.accessibility.talkback.rotor;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.StringRes;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.utils.SharedPreferencesUtils;
import com.google.android.libraries.accessibility.utils.log.LogUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Harold's rotor item schema (layer 4, Batch D): the 50 Rotor Items, in VoiceOver's
 * photographed default order, with the photographed default checkmarks as Harold's defaults.
 *
 * <p>The source of truth for the item set, the order, and the defaults is James's VoiceOver
 * reference photos (phase4/VOICEOVER-ROTOR-REFERENCE.md, photos 2–6, 18–30, 37): 50 items,
 * 14 of them checked by default (Characters, Words, Lines, Speaking Rate, Containers,
 * Headings, Links, Form Controls, Typing Mode, Audio Destination, Direct Touch, Misspelled
 * Words, Copied Speech, Image Recognition). "Actions" is deliberately not a row: in both
 * VoiceOver and Harold it is a contextual rotor state, not a settings entry (plan §3, C1).
 * No "Language" row exists — the photos show "Voices" (plan §3, C2/Q3b).
 *
 * <p>Each item carries the engine binding recorded in the layer-4 plan (§4.3): {@link
 * EngineBinding} names the {@code SelectorController.Setting} that performs the item's step
 * where one exists, and {@link Disposition} records whether that binding is complete
 * (ENGINE), partial (PARTIAL — the gap is stated in the plan), or absent in 1.0 (STORE — the
 * row and its default exist; no engine consumes it). Batch E consumes this schema; items
 * whose binding is {@link EngineBinding#NONE} never enter the rotor cycle in 1.0.
 *
 * <p>Storage follows the layer-3 pattern (see {@code PronunciationDictionary}): the user's
 * configuration is a single JSON string in the device-protected default SharedPreferences,
 * written only by the settings UI (through {@link #saveConfiguration}); the photographed
 * defaults are a read-time default, never persisted until the user changes something, so a
 * fresh install shows exactly the photographed list. The same pattern stores the enabled
 * sets of the two recognition rotors (§4.2a/b), whose item sets are declared at the bottom
 * of this file.
 */
public enum RotorItem {
  CHARACTERS("characters", R.string.title_harold_rotor_item_characters, true,
      Disposition.ENGINE, EngineBinding.GRANULARITY_CHARACTERS),
  WORDS("words", R.string.title_harold_rotor_item_words, true,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WORDS),
  LINES("lines", R.string.title_harold_rotor_item_lines, true,
      Disposition.ENGINE, EngineBinding.GRANULARITY_LINES),
  TEXT_SELECTION("text_selection", R.string.title_harold_rotor_item_text_selection, false,
      Disposition.PARTIAL, EngineBinding.NONE),
  SPEAKING_RATE("speaking_rate", R.string.title_harold_rotor_item_speaking_rate, true,
      Disposition.ENGINE, EngineBinding.SPEECH_RATE),
  SPEECH_VOLUME("speech_volume", R.string.title_harold_rotor_item_speech_volume, false,
      Disposition.ENGINE, EngineBinding.CHANGE_ACCESSIBILITY_VOLUME),
  AUDIO_DUCKING("audio_ducking", R.string.title_harold_rotor_item_audio_ducking, false,
      Disposition.ENGINE, EngineBinding.AUDIO_FOCUS),
  AUDIO_DUCKING_AMOUNT("audio_ducking_amount",
      R.string.title_harold_rotor_item_audio_ducking_amount, false,
      Disposition.STORE, EngineBinding.NONE),
  PUNCTUATION("punctuation", R.string.title_harold_rotor_item_punctuation, false,
      Disposition.ENGINE, EngineBinding.PUNCTUATION),
  SOUNDS("sounds", R.string.title_harold_rotor_item_sounds, false,
      Disposition.STORE, EngineBinding.NONE),
  HINTS("hints", R.string.title_harold_rotor_item_hints, false,
      Disposition.PARTIAL, EngineBinding.NONE),
  VOICES("voices", R.string.title_harold_rotor_item_voices, false,
      Disposition.ENGINE, EngineBinding.LANGUAGE),
  BRAILLE_TABLE("braille_table", R.string.title_harold_rotor_item_braille_table, false,
      Disposition.PARTIAL, EngineBinding.NONE),
  BRAILLE_AUTO_ADVANCE_SPEED("braille_auto_advance_speed",
      R.string.title_harold_rotor_item_braille_auto_advance_speed, false,
      Disposition.STORE, EngineBinding.NONE),
  ACTIVITIES("activities", R.string.title_harold_rotor_item_activities, false,
      Disposition.STORE, EngineBinding.NONE),
  BRAILLE_SCREEN_INPUT("braille_screen_input",
      R.string.title_harold_rotor_item_braille_screen_input, false,
      Disposition.PARTIAL, EngineBinding.NONE),
  HANDWRITING("handwriting", R.string.title_harold_rotor_item_handwriting, false,
      Disposition.STORE, EngineBinding.NONE),
  SCREEN_RECOGNITION("screen_recognition",
      R.string.title_harold_rotor_item_screen_recognition, false,
      Disposition.STORE, EngineBinding.NONE),
  TOGGLE_LIVE_REGIONS("toggle_live_regions",
      R.string.title_harold_rotor_item_toggle_live_regions, false,
      Disposition.STORE, EngineBinding.NONE),
  CONTAINERS("containers", R.string.title_harold_rotor_item_containers, true,
      Disposition.ENGINE, EngineBinding.GRANULARITY_CONTAINERS),
  HEADINGS("headings", R.string.title_harold_rotor_item_headings, true,
      Disposition.ENGINE, EngineBinding.GRANULARITY_HEADINGS),
  LINKS("links", R.string.title_harold_rotor_item_links, true,
      Disposition.ENGINE, EngineBinding.GRANULARITY_LINKS),
  FORM_CONTROLS("form_controls", R.string.title_harold_rotor_item_form_controls, true,
      Disposition.ENGINE, EngineBinding.GRANULARITY_CONTROLS),
  RADIO_GROUPS("radio_groups", R.string.title_harold_rotor_item_radio_groups, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_RADIOS),
  TABLES("tables", R.string.title_harold_rotor_item_tables, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_TABLES),
  LISTS("lists", R.string.title_harold_rotor_item_lists, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_LISTS),
  LANDMARKS("landmarks", R.string.title_harold_rotor_item_landmarks, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_LANDMARKS),
  ARTICLES("articles", R.string.title_harold_rotor_item_articles, false,
      Disposition.PARTIAL, EngineBinding.GRANULARITY_WEB_LISTITEMS),
  VISITED_LINKS("visited_links", R.string.title_harold_rotor_item_visited_links, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_VISITED_LINKS),
  NON_VISITED_LINKS("non_visited_links", R.string.title_harold_rotor_item_non_visited_links,
      false, Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_UNVISITED_LINKS),
  BUTTONS("buttons", R.string.title_harold_rotor_item_buttons, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_BUTTONS),
  TEXT_FIELDS("text_fields", R.string.title_harold_rotor_item_text_fields, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_EDITFIELDS),
  SEARCH_FIELDS("search_fields", R.string.title_harold_rotor_item_search_fields, false,
      Disposition.PARTIAL, EngineBinding.GRANULARITY_SEARCH),
  CHECKBOXES("checkboxes", R.string.title_harold_rotor_item_checkboxes, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_CHECKBOXES),
  IMAGES("images", R.string.title_harold_rotor_item_images, false,
      Disposition.ENGINE, EngineBinding.GRANULARITY_WEB_GRAPHICS),
  STATIC_TEXT("static_text", R.string.title_harold_rotor_item_static_text, false,
      Disposition.STORE, EngineBinding.NONE),
  ZOOM("zoom", R.string.title_harold_rotor_item_zoom, false,
      Disposition.STORE, EngineBinding.NONE),
  SAME_ITEM("same_item", R.string.title_harold_rotor_item_same_item, false,
      Disposition.STORE, EngineBinding.NONE),
  VERTICAL_NAVIGATION("vertical_navigation",
      R.string.title_harold_rotor_item_vertical_navigation, false,
      Disposition.PARTIAL, EngineBinding.NONE),
  TYPING_MODE("typing_mode", R.string.title_harold_rotor_item_typing_mode, true,
      Disposition.PARTIAL, EngineBinding.NONE),
  SLIDE_TO_TYPE("slide_to_type", R.string.title_harold_rotor_item_slide_to_type, false,
      Disposition.STORE, EngineBinding.NONE),
  AUDIO_DESTINATION("audio_destination", R.string.title_harold_rotor_item_audio_destination,
      true, Disposition.STORE, EngineBinding.NONE),
  DESCRIBE_IMAGES("describe_images", R.string.title_harold_rotor_item_describe_images, false,
      Disposition.PARTIAL, EngineBinding.NONE),
  DIRECT_TOUCH("direct_touch", R.string.title_harold_rotor_item_direct_touch, true,
      Disposition.ENGINE, EngineBinding.DIRECT_TOUCH),
  NAVIGATION_STYLE("navigation_style", R.string.title_harold_rotor_item_navigation_style,
      false, Disposition.STORE, EngineBinding.NONE),
  TEXT_NAVIGATION("text_navigation", R.string.title_harold_rotor_item_text_navigation, false,
      Disposition.PARTIAL, EngineBinding.NONE),
  MISSPELLED_WORDS("misspelled_words", R.string.title_harold_rotor_item_misspelled_words,
      true, Disposition.ENGINE, EngineBinding.GRANULARITY_TYPO),
  LIVE_RECOGNITION("live_recognition", R.string.title_harold_rotor_item_live_recognition,
      false, Disposition.STORE, EngineBinding.NONE),
  COPIED_SPEECH("copied_speech", R.string.title_harold_rotor_item_copied_speech, true,
      Disposition.PARTIAL, EngineBinding.NONE),
  IMAGE_RECOGNITION("image_recognition", R.string.title_harold_rotor_item_image_recognition,
      true, Disposition.STORE, EngineBinding.NONE);

  /** How completely the base performs this item's rotor step (plan §4.3). */
  public enum Disposition {
    /** A SelectorController Setting performs the step. */
    ENGINE,
    /** An adjacent base mechanism performs part of it; the gap is stated in plan §4.3. */
    PARTIAL,
    /** Row and photographed default only; no engine consumes the item in 1.0. */
    STORE
  }

  /**
   * The {@code SelectorController.Setting} that performs this item's step, named exactly as
   * in {@code SelectorController}. {@link #NONE} where §4.3 names no Setting (the adjacent
   * mechanisms for PARTIAL items are prose in the plan, not Settings). ARTICLES and
   * SEARCH_FIELDS carry the closest Setting the plan names for them; both stay PARTIAL.
   */
  public enum EngineBinding {
    NONE,
    GRANULARITY_CHARACTERS,
    GRANULARITY_WORDS,
    GRANULARITY_LINES,
    SPEECH_RATE,
    CHANGE_ACCESSIBILITY_VOLUME,
    AUDIO_FOCUS,
    PUNCTUATION,
    LANGUAGE,
    GRANULARITY_CONTAINERS,
    GRANULARITY_HEADINGS,
    GRANULARITY_LINKS,
    GRANULARITY_CONTROLS,
    GRANULARITY_WEB_RADIOS,
    GRANULARITY_WEB_TABLES,
    GRANULARITY_WEB_LISTS,
    GRANULARITY_WEB_LANDMARKS,
    GRANULARITY_WEB_LISTITEMS,
    GRANULARITY_SEARCH,
    GRANULARITY_WEB_VISITED_LINKS,
    GRANULARITY_WEB_UNVISITED_LINKS,
    GRANULARITY_WEB_BUTTONS,
    GRANULARITY_WEB_EDITFIELDS,
    GRANULARITY_WEB_CHECKBOXES,
    GRANULARITY_WEB_GRAPHICS,
    GRANULARITY_TYPO,
    // HAROLD (Stage G): the DIRECT_TOUCH binding, added together with
    // SelectorController.Setting.DIRECT_TOUCH, as the Stage F staging note
    // anticipated; the pair is the Batch O final form.
    DIRECT_TOUCH
  }

  private static final String TAG = "RotorItem";

  private static final String JSON_KEY = "key";
  private static final String JSON_ENABLED = "enabled";

  /** Stable storage key for this item; written into the user's saved configuration. */
  public final String key;

  /** The item's settings-row label. */
  public final @StringRes int labelResId;

  /** The photographed default: true when the item is checked (in the rotor) by default. */
  public final boolean defaultEnabled;

  /** Whether the base performs this item's step (plan §4.3). */
  public final Disposition disposition;

  /** The SelectorController Setting that performs the step, or {@link EngineBinding#NONE}. */
  public final EngineBinding binding;

  RotorItem(
      String key,
      @StringRes int labelResId,
      boolean defaultEnabled,
      Disposition disposition,
      EngineBinding binding) {
    this.key = key;
    this.labelResId = labelResId;
    this.defaultEnabled = defaultEnabled;
    this.disposition = disposition;
    this.binding = binding;
  }

  /** The item with this storage key, or null when the key names no item in this schema. */
  public static @Nullable RotorItem fromKey(String key) {
    for (RotorItem item : values()) {
      if (item.key.equals(key)) {
        return item;
      }
    }
    return null;
  }

  /** The user's rotor configuration: every item, in the user's order, plus the enabled set. */
  public static final class Configuration {
    public final List<RotorItem> orderedItems;
    public final Set<RotorItem> enabledItems;

    public Configuration(List<RotorItem> orderedItems, Set<RotorItem> enabledItems) {
      this.orderedItems = Collections.unmodifiableList(new ArrayList<>(orderedItems));
      Set<RotorItem> enabledCopy = EnumSet.noneOf(RotorItem.class);
      enabledCopy.addAll(enabledItems);
      this.enabledItems = Collections.unmodifiableSet(enabledCopy);
    }
  }

  private static Configuration defaultConfiguration() {
    List<RotorItem> ordered = new ArrayList<>();
    Set<RotorItem> enabled = EnumSet.noneOf(RotorItem.class);
    for (RotorItem item : values()) {
      ordered.add(item);
      if (item.defaultEnabled) {
        enabled.add(item);
      }
    }
    return new Configuration(ordered, enabled);
  }

  /**
   * The user's rotor configuration. Until the user changes anything in the Rotor Items
   * settings, this is the photographed default (schema order, photographed checkmarks); the
   * default is computed at read time, not stored. Items added to the schema after the
   * user's last save join at the end with their photographed defaults, so an upgrade never
   * silently drops a rotor item. Unreadable stored data falls back to the defaults.
   */
  public static Configuration loadConfiguration(Context context) {
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    String prefKey = context.getString(R.string.pref_harold_rotor_items_key);
    if (!prefs.contains(prefKey)) {
      return defaultConfiguration();
    }
    String json = prefs.getString(prefKey, null);
    if (json == null) {
      return defaultConfiguration();
    }
    try {
      JSONArray array = new JSONArray(json);
      List<RotorItem> ordered = new ArrayList<>();
      Set<RotorItem> enabled = EnumSet.noneOf(RotorItem.class);
      for (int i = 0; i < array.length(); i++) {
        JSONObject object = array.optJSONObject(i);
        if (object == null) {
          continue;
        }
        RotorItem item = fromKey(object.optString(JSON_KEY, ""));
        if (item == null || ordered.contains(item)) {
          continue;
        }
        ordered.add(item);
        if (object.optBoolean(JSON_ENABLED, item.defaultEnabled)) {
          enabled.add(item);
        }
      }
      for (RotorItem item : values()) {
        if (!ordered.contains(item)) {
          ordered.add(item);
          if (item.defaultEnabled) {
            enabled.add(item);
          }
        }
      }
      return new Configuration(ordered, enabled);
    } catch (JSONException e) {
      // Stored data is corrupt (nothing in Harold writes it except saveConfiguration, which
      // always writes well-formed JSON). Fall back to the photographed defaults rather than
      // presenting an empty or partial rotor; the next save rewrites the value cleanly.
      LogUtils.e(TAG, "Rotor items preference is unreadable; using the photographed defaults.");
      return defaultConfiguration();
    }
  }

  /** Persists the full rotor configuration, replacing whatever was stored. */
  public static void saveConfiguration(
      Context context, List<RotorItem> orderedItems, Set<RotorItem> enabledItems) {
    JSONArray array = new JSONArray();
    for (RotorItem item : orderedItems) {
      try {
        JSONObject object = new JSONObject();
        object.put(JSON_KEY, item.key);
        object.put(JSON_ENABLED, enabledItems.contains(item));
        array.put(object);
      } catch (JSONException e) {
        // JSONObject.put with these value types does not throw in practice; skip the item
        // rather than fail the whole save if it ever does.
        LogUtils.e(TAG, "Skipping a rotor item that could not be encoded.");
      }
    }
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    SharedPreferencesUtils.putStringPref(
        prefs, context.getResources(), R.string.pref_harold_rotor_items_key, array.toString());
  }

  /** One item of the Live Recognition Rotor (plan §4.2a, photo 7). All default-checked. */
  public enum LiveRecognitionItem {
    SCENES("scenes", R.string.title_harold_live_recognition_item_scenes),
    POINT_AND_SPEAK("point_and_speak",
        R.string.title_harold_live_recognition_item_point_and_speak),
    TEXT("text", R.string.title_harold_live_recognition_item_text),
    ASK("ask", R.string.title_harold_live_recognition_item_ask),
    ACTIVITIES("activities", R.string.title_harold_live_recognition_item_activities);

    /** Stable storage key for this item. */
    public final String key;

    /** The item's settings-row label. */
    public final @StringRes int labelResId;

    /** The photographed default: every Live Recognition item is checked by default. */
    public final boolean defaultEnabled = true;

    LiveRecognitionItem(String key, @StringRes int labelResId) {
      this.key = key;
      this.labelResId = labelResId;
    }
  }

  /** One item of the Image Recognition Rotor (plan §4.2b, photos 8, 35). All default-checked. */
  public enum ImageRecognitionItem {
    INTELLIGENT_IMAGE_DESCRIPTION("intelligent_image_description",
        R.string.title_harold_image_recognition_item_intelligent_image_description),
    ASK_ABOUT_IMAGE("ask_about_image",
        R.string.title_harold_image_recognition_item_ask_about_image),
    EXPLORE_IMAGE("explore_image", R.string.title_harold_image_recognition_item_explore_image),
    ASK_ABOUT_SCREEN("ask_about_screen",
        R.string.title_harold_image_recognition_item_ask_about_screen),
    EXPLORE_SCREEN("explore_screen",
        R.string.title_harold_image_recognition_item_explore_screen),
    INTELLIGENT_SCREEN_DESCRIPTION("intelligent_screen_description",
        R.string.title_harold_image_recognition_item_intelligent_screen_description),
    SAVE_INTELLIGENT_IMAGE_DESCRIPTION("save_intelligent_image_description",
        R.string.title_harold_image_recognition_item_save_intelligent_image_description);

    /** Stable storage key for this item. */
    public final String key;

    /** The item's settings-row label. */
    public final @StringRes int labelResId;

    /** The photographed default: every Image Recognition item is checked by default. */
    public final boolean defaultEnabled = true;

    ImageRecognitionItem(String key, @StringRes int labelResId) {
      this.key = key;
      this.labelResId = labelResId;
    }
  }

  /**
   * The Live Recognition items the user has enabled. Until the user changes anything, this
   * is the photographed default (all five items). The recognition engine itself is
   * future-layer work (plan §4.2a); this is the settings storage it will read.
   */
  public static Set<LiveRecognitionItem> loadEnabledLiveRecognitionItems(Context context) {
    Set<String> defaultKeys = new LinkedHashSet<>();
    for (LiveRecognitionItem item : LiveRecognitionItem.values()) {
      if (item.defaultEnabled) {
        defaultKeys.add(item.key);
      }
    }
    Set<String> keys =
        loadEnabledKeySet(context, R.string.pref_harold_live_recognition_rotor_key, defaultKeys);
    Set<LiveRecognitionItem> items = EnumSet.noneOf(LiveRecognitionItem.class);
    for (LiveRecognitionItem item : LiveRecognitionItem.values()) {
      if (keys.contains(item.key)) {
        items.add(item);
      }
    }
    return items;
  }

  /** Persists the enabled Live Recognition items, replacing whatever was stored. */
  public static void saveEnabledLiveRecognitionItems(
      Context context, Set<LiveRecognitionItem> enabledItems) {
    Set<String> keys = new LinkedHashSet<>();
    for (LiveRecognitionItem item : enabledItems) {
      keys.add(item.key);
    }
    saveEnabledKeySet(context, R.string.pref_harold_live_recognition_rotor_key, keys);
  }

  /**
   * The Image Recognition items the user has enabled. Until the user changes anything, this
   * is the photographed default (all seven items). The recognition engine itself is
   * future-layer work (plan §4.2b); this is the settings storage it will read.
   */
  public static Set<ImageRecognitionItem> loadEnabledImageRecognitionItems(Context context) {
    Set<String> defaultKeys = new LinkedHashSet<>();
    for (ImageRecognitionItem item : ImageRecognitionItem.values()) {
      if (item.defaultEnabled) {
        defaultKeys.add(item.key);
      }
    }
    Set<String> keys =
        loadEnabledKeySet(
            context, R.string.pref_harold_image_recognition_rotor_key, defaultKeys);
    Set<ImageRecognitionItem> items = EnumSet.noneOf(ImageRecognitionItem.class);
    for (ImageRecognitionItem item : ImageRecognitionItem.values()) {
      if (keys.contains(item.key)) {
        items.add(item);
      }
    }
    return items;
  }

  /** Persists the enabled Image Recognition items, replacing whatever was stored. */
  public static void saveEnabledImageRecognitionItems(
      Context context, Set<ImageRecognitionItem> enabledItems) {
    Set<String> keys = new LinkedHashSet<>();
    for (ImageRecognitionItem item : enabledItems) {
      keys.add(item.key);
    }
    saveEnabledKeySet(context, R.string.pref_harold_image_recognition_rotor_key, keys);
  }

  /**
   * Reads a recognition rotor's stored enabled-key set (a JSON array of item keys). Absent
   * or unreadable data yields {@code defaultKeys}: the photographed defaults are a read-time
   * default, exactly as for the rotor configuration.
   */
  private static Set<String> loadEnabledKeySet(
      Context context, @StringRes int prefKeyResId, Set<String> defaultKeys) {
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    String prefKey = context.getString(prefKeyResId);
    if (!prefs.contains(prefKey)) {
      return new LinkedHashSet<>(defaultKeys);
    }
    String json = prefs.getString(prefKey, null);
    if (json == null) {
      return new LinkedHashSet<>(defaultKeys);
    }
    try {
      JSONArray array = new JSONArray(json);
      Set<String> keys = new LinkedHashSet<>();
      for (int i = 0; i < array.length(); i++) {
        String key = array.optString(i, "");
        if (!key.isEmpty()) {
          keys.add(key);
        }
      }
      return keys;
    } catch (JSONException e) {
      LogUtils.e(
          TAG, "Recognition rotor preference is unreadable; using the photographed defaults.");
      return new LinkedHashSet<>(defaultKeys);
    }
  }

  private static void saveEnabledKeySet(
      Context context, @StringRes int prefKeyResId, Set<String> enabledKeys) {
    JSONArray array = new JSONArray();
    for (String key : enabledKeys) {
      array.put(key);
    }
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    SharedPreferencesUtils.putStringPref(
        prefs, context.getResources(), prefKeyResId, array.toString());
  }
}
