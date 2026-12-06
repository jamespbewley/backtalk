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

package com.google.android.accessibility.talkback.preference.base;

import android.content.Context;
import android.os.Bundle;
import androidx.preference.PreferenceCategory;
import com.google.android.accessibility.material.preference.AccessibilitySuiteCheckBoxPreference;
import com.google.android.accessibility.material.preference.AccessibilitySuitePreference;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.rotor.RotorItem;
import com.google.android.accessibility.talkback.rotor.RotorItem.ImageRecognitionItem;
import com.google.android.accessibility.talkback.rotor.RotorItem.LiveRecognitionItem;
import com.google.android.libraries.accessibility.utils.log.LogUtils;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Harold's recognition rotor settings screen (layer 4, Batch D): one fragment, two
 * instances — the Live Recognition Rotor (plan §4.2a, photo 7: five items) and the Image
 * Recognition Rotor (plan §4.2b, photos 8 and 35: seven items). Every item is checked by
 * default, as photographed.
 *
 * <p>Which rotor an instance shows arrives as the fragment argument {@link #ARG_ROTOR_KIND}:
 * the Rotor page's rows carry it as a preference {@code <extra>}, which the settings host
 * forwards to the started fragment's arguments (the same extras the host's {@code
 * FRAGMENT_ARGS} path carries). A missing or unrecognized argument falls back to the Live
 * Recognition Rotor and logs the fact; the two pages are verified against each other at the
 * install gates.
 *
 * <p>The rows are built at runtime (the layer-3 dictionary-fragment precedent): rows are
 * non-persistent checkboxes, and every toggle goes through {@link RotorItem}'s storage, so
 * what the user sees here is exactly what the future recognition engine will read. The
 * recognition engines themselves are future-layer work (plan §4.2a/b, Q11) — these pages
 * hold the item lists and defaults only.
 */
public class RecognitionRotorFragment extends TalkbackBaseFragment {

  private static final String TAG = "RecognitionRotorFragment";

  /** Fragment argument selecting which recognition rotor the instance shows. */
  public static final String ARG_ROTOR_KIND = "harold_recognition_rotor_kind";

  /** {@link #ARG_ROTOR_KIND} value for the Live Recognition Rotor. */
  public static final String KIND_LIVE = "live";

  /** {@link #ARG_ROTOR_KIND} value for the Image Recognition Rotor. */
  public static final String KIND_IMAGE = "image";

  private @Nullable Context context;
  private @Nullable PreferenceCategory itemsCategory;

  public RecognitionRotorFragment() {
    super(R.xml.recognition_rotor_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(
        isImageRotor()
            ? R.string.title_harold_image_recognition_rotor
            : R.string.title_harold_live_recognition_rotor);
  }

  @Override
  public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
    super.onCreatePreferences(savedInstanceState, rootKey);
    context = getContext();
    if (context == null) {
      return;
    }
    itemsCategory =
        (PreferenceCategory)
            findPreference(getString(R.string.pref_harold_recognition_rotor_category_key));
    refreshItems();
  }

  private boolean isImageRotor() {
    Bundle arguments = getArguments();
    if (arguments == null) {
      LogUtils.e(TAG, "No arguments; showing the Live Recognition Rotor.");
      return false;
    }
    String kind = arguments.getString(ARG_ROTOR_KIND);
    if (KIND_IMAGE.equals(kind)) {
      return true;
    }
    if (!KIND_LIVE.equals(kind)) {
      LogUtils.e(TAG, "Unrecognized rotor kind '%s'; showing the Live Recognition Rotor.", kind);
    }
    return false;
  }

  /** Rebuilds the item rows from storage for this instance's rotor. */
  private void refreshItems() {
    if (context == null || itemsCategory == null) {
      return;
    }
    final Context localContext = context;
    itemsCategory.removeAll();
    if (isImageRotor()) {
      Set<ImageRecognitionItem> enabledItems =
          RotorItem.loadEnabledImageRecognitionItems(localContext);
      for (ImageRecognitionItem item : ImageRecognitionItem.values()) {
        itemsCategory.addPreference(
            createRow(
                localContext,
                "harold_image_recognition_item_" + item.key,
                item.labelResId,
                enabledItems.contains(item),
                newValue -> {
                  Set<ImageRecognitionItem> updated =
                      RotorItem.loadEnabledImageRecognitionItems(localContext);
                  if (newValue) {
                    updated.add(item);
                  } else {
                    updated.remove(item);
                  }
                  RotorItem.saveEnabledImageRecognitionItems(localContext, updated);
                }));
      }
      // The photographed page caption (photo 35), as the page's last row.
      AccessibilitySuitePreference captionPreference =
          new AccessibilitySuitePreference(localContext);
      captionPreference.setPersistent(false);
      captionPreference.setSelectable(false);
      captionPreference.setTitle(R.string.harold_image_recognition_rotor_caption);
      itemsCategory.addPreference(captionPreference);
    } else {
      Set<LiveRecognitionItem> enabledItems =
          RotorItem.loadEnabledLiveRecognitionItems(localContext);
      for (LiveRecognitionItem item : LiveRecognitionItem.values()) {
        itemsCategory.addPreference(
            createRow(
                localContext,
                "harold_live_recognition_item_" + item.key,
                item.labelResId,
                enabledItems.contains(item),
                newValue -> {
                  Set<LiveRecognitionItem> updated =
                      RotorItem.loadEnabledLiveRecognitionItems(localContext);
                  if (newValue) {
                    updated.add(item);
                  } else {
                    updated.remove(item);
                  }
                  RotorItem.saveEnabledLiveRecognitionItems(localContext, updated);
                }));
      }
    }
  }

  /** Callback for a row toggle, carrying the row's new checked state. */
  private interface ToggleHandler {
    void onToggle(boolean newValue);
  }

  private AccessibilitySuiteCheckBoxPreference createRow(
      Context context, String rowKey, int labelResId, boolean checked,
      ToggleHandler toggleHandler) {
    AccessibilitySuiteCheckBoxPreference rowPreference =
        new AccessibilitySuiteCheckBoxPreference(context);
    rowPreference.setPersistent(false);
    rowPreference.setKey(rowKey);
    rowPreference.setTitle(labelResId);
    rowPreference.setChecked(checked);
    rowPreference.setOnPreferenceChangeListener(
        (preference, newValue) -> {
          toggleHandler.onToggle((Boolean) newValue);
          return true;
        });
    return rowPreference;
  }
}
