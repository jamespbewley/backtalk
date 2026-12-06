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
import android.widget.ArrayAdapter;
import androidx.preference.PreferenceCategory;
import com.google.android.accessibility.material.preference.AccessibilitySuiteCheckBoxPreference;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.rotor.RotorItem;
import com.google.android.accessibility.utils.material.A11yAlertDialogWrapper;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Harold's Rotor Items settings screen (layer 4, Batch D): the 50 rotor items from {@link
 * RotorItem}, in the user's order, each row showing the item's name, its position in the
 * list, and a checkbox for whether it appears in the rotor.
 *
 * <p>The rows are built at runtime from {@link RotorItem#loadConfiguration} (the layer-3
 * dictionary-fragment precedent): rows are non-persistent preferences, and every change goes
 * through {@link RotorItem#saveConfiguration}, so what the user sees here is exactly what
 * the rotor engine reads. Until the user changes anything, the list is VoiceOver's
 * photographed default order with the photographed default checkmarks.
 *
 * <p>Reorder: the base preference framework has no drag-reorder, so each row's own menu —
 * opened by activating the row — offers Move up and Move down alongside Turn on / Turn off
 * (plan §4.3: decision 11's reorder, adapted in mechanics). Move up is omitted on the first
 * row and Move down on the last.
 */
public class RotorItemsFragment extends TalkbackBaseFragment {

  private static final int ACTION_TOGGLE = 0;
  private static final int ACTION_MOVE_UP = 1;
  private static final int ACTION_MOVE_DOWN = 2;

  private @Nullable Context context;
  private @Nullable PreferenceCategory itemsCategory;

  public RotorItemsFragment() {
    super(R.xml.rotor_items_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(R.string.title_harold_rotor_items);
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
            findPreference(getString(R.string.pref_harold_rotor_items_category_key));
    refreshItems();
  }

  /** Rebuilds the item rows from storage. Called after every change. */
  private void refreshItems() {
    if (context == null || itemsCategory == null) {
      return;
    }
    itemsCategory.removeAll();
    RotorItem.Configuration configuration = RotorItem.loadConfiguration(context);
    List<RotorItem> orderedItems = configuration.orderedItems;
    for (int i = 0; i < orderedItems.size(); i++) {
      final int index = i;
      final RotorItem item = orderedItems.get(i);
      AccessibilitySuiteCheckBoxPreference itemPreference =
          new AccessibilitySuiteCheckBoxPreference(context) {
            @Override
            protected void onClick() {
              // The row's own menu replaces the checkbox's native toggle: it offers the
              // toggle plus the Move up / Move down row actions.
              showItemActions(item, index);
            }
          };
      itemPreference.setPersistent(false);
      itemPreference.setKey("harold_rotor_item_" + item.key);
      itemPreference.setTitle(item.labelResId);
      itemPreference.setSummary(itemSummary(item, index, orderedItems.size()));
      itemPreference.setChecked(configuration.enabledItems.contains(item));
      itemPreference.setOrder(index);
      itemsCategory.addPreference(itemPreference);
    }
  }

  /**
   * The row's summary: its position in the list, plus — for the two items whose plan §4.3
   * entries require the rider sentence to be stated in the summary (Articles, Direct
   * Touch) — the sentence. Batch D (FLAG 5) held both sentences back with this fragment;
   * they land with it in Batch O, the Direct Touch sentence in the form James approved
   * (spec section 6, candidate 1) now that the binding it describes is real.
   */
  private String itemSummary(RotorItem item, int index, int itemCount) {
    String summary = getString(R.string.template_harold_item_position, index + 1, itemCount);
    if (item == RotorItem.ARTICLES) {
      summary += ". " + getString(R.string.summary_harold_rotor_item_articles_note);
    } else if (item == RotorItem.DIRECT_TOUCH) {
      summary += ". " + getString(R.string.summary_harold_rotor_item_direct_touch_note);
    }
    return summary;
  }

  /** Shows the row's menu: Turn on / Turn off, plus Move up / Move down where they apply. */
  private void showItemActions(RotorItem item, int index) {
    if (context == null || getActivity() == null) {
      return;
    }
    RotorItem.Configuration configuration = RotorItem.loadConfiguration(context);
    boolean enabled = configuration.enabledItems.contains(item);
    int itemCount = configuration.orderedItems.size();
    List<CharSequence> labels = new ArrayList<>();
    List<Integer> actions = new ArrayList<>();
    labels.add(
        getString(
            enabled ? R.string.harold_rotor_action_turn_off : R.string.harold_rotor_action_turn_on));
    actions.add(ACTION_TOGGLE);
    if (index > 0) {
      labels.add(getString(R.string.harold_rotor_action_move_up));
      actions.add(ACTION_MOVE_UP);
    }
    if (index < itemCount - 1) {
      labels.add(getString(R.string.harold_rotor_action_move_down));
      actions.add(ACTION_MOVE_DOWN);
    }
    ArrayAdapter<CharSequence> adapter =
        new ArrayAdapter<>(context, android.R.layout.simple_list_item_1, labels);
    A11yAlertDialogWrapper dialog =
        A11yAlertDialogWrapper.materialDialogBuilder(
                context, getActivity().getSupportFragmentManager())
            .setTitle(item.labelResId)
            .setAdapter(
                adapter, (dialogInterface, which) -> applyItemAction(item, actions.get(which)))
            .setNegativeButton(android.R.string.cancel, null)
            .create();
    dialog.show();
  }

  /** Applies one menu action to the stored configuration and rebuilds the rows. */
  private void applyItemAction(RotorItem item, int action) {
    if (context == null) {
      return;
    }
    RotorItem.Configuration configuration = RotorItem.loadConfiguration(context);
    List<RotorItem> orderedItems = new ArrayList<>(configuration.orderedItems);
    Set<RotorItem> enabledItems = EnumSet.noneOf(RotorItem.class);
    enabledItems.addAll(configuration.enabledItems);
    int currentIndex = orderedItems.indexOf(item);
    if (currentIndex < 0) {
      return;
    }
    switch (action) {
      case ACTION_TOGGLE:
        if (!enabledItems.remove(item)) {
          enabledItems.add(item);
        }
        break;
      case ACTION_MOVE_UP:
        if (currentIndex > 0) {
          Collections.swap(orderedItems, currentIndex, currentIndex - 1);
        }
        break;
      case ACTION_MOVE_DOWN:
        if (currentIndex < orderedItems.size() - 1) {
          Collections.swap(orderedItems, currentIndex, currentIndex + 1);
        }
        break;
      default:
        return;
    }
    RotorItem.saveConfiguration(context, orderedItems, enabledItems);
    refreshItems();
  }
}
