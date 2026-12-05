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
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.TwoStatePreference;
import com.google.android.accessibility.material.preference.AccessibilitySuitePreference;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.pronunciation.PronunciationDictionary;
import com.google.android.accessibility.talkback.pronunciation.PronunciationDictionary.Entry;
import com.google.android.accessibility.utils.material.A11yAlertDialogWrapper;
import java.util.ArrayList;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Harold settings screen for the pronunciation dictionary (layer 3).
 *
 * <p>The screen is a switch (persisted by the preference framework to the same key {@link
 * PronunciationDictionary} reads), the list of entries, and an "Add a word" row. The entry
 * rows are built at runtime from {@link PronunciationDictionary#loadEntries}; every mutation
 * goes through {@link PronunciationDictionary#saveEntries}, and the running service's
 * dictionary picks the change up live through its preference-change listener — no restart.
 *
 * <p>Accessibility: every row is a standard preference with a title (the word) and a summary
 * (its pronunciation); the add/edit dialog's fields have visible labels bound with {@code
 * android:labelFor} plus example hints (see {@code pronunciation_entry_dialog.xml}), and its
 * buttons are labeled Save / Delete / Cancel.
 */
public class PronunciationDictionaryFragment extends TalkbackBaseFragment {

  private @Nullable Context context;
  private @Nullable TwoStatePreference enabledSwitch;
  private @Nullable PreferenceCategory entriesCategory;
  private @Nullable Preference addPreference;

  public PronunciationDictionaryFragment() {
    super(R.xml.pronunciation_dictionary_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(R.string.title_pref_harold_pronunciation_dictionary);
  }

  @Override
  public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
    super.onCreatePreferences(savedInstanceState, rootKey);
    context = getContext();
    if (context == null) {
      return;
    }

    enabledSwitch =
        (TwoStatePreference)
            findPreference(getString(R.string.pref_harold_pronunciation_enabled_key));
    entriesCategory =
        (PreferenceCategory)
            findPreference(getString(R.string.pref_harold_pronunciation_entries_category_key));
    addPreference = findPreference(getString(R.string.pref_harold_pronunciation_add_key));

    if (enabledSwitch != null) {
      enabledSwitch.setOnPreferenceChangeListener(
          (preference, newValue) -> {
            // The framework persists the new value after this returns true; refresh with the
            // incoming value because the switch's checked state has not flipped yet.
            refreshEntries((Boolean) newValue);
            return true;
          });
    }
    if (addPreference != null) {
      addPreference.setOnPreferenceClickListener(
          preference -> {
            showEntryDialog(/* existing= */ null, /* index= */ -1);
            return true;
          });
    }
    refreshEntries(PronunciationDictionary.isEnabled(context));
  }

  /** Rebuilds the entry rows from storage. Called after every mutation. */
  private void refreshEntries(boolean dictionaryEnabled) {
    if (context == null || entriesCategory == null) {
      return;
    }
    entriesCategory.removeAll();
    List<Entry> entries = PronunciationDictionary.loadEntries(context);
    if (entries.isEmpty()) {
      AccessibilitySuitePreference emptyPreference = new AccessibilitySuitePreference(context);
      emptyPreference.setPersistent(false);
      emptyPreference.setSelectable(false);
      emptyPreference.setTitle(R.string.value_harold_pronunciation_no_entries);
      entriesCategory.addPreference(emptyPreference);
    } else {
      for (int i = 0; i < entries.size(); i++) {
        final int index = i;
        final Entry entry = entries.get(i);
        AccessibilitySuitePreference entryPreference =
            new AccessibilitySuitePreference(context);
        entryPreference.setPersistent(false);
        entryPreference.setKey("harold_pronunciation_entry_" + index);
        entryPreference.setTitle(entry.word);
        entryPreference.setSummary(
            getString(R.string.summary_harold_pronunciation_entry, entry.pronunciation));
        entryPreference.setOnPreferenceClickListener(
            preference -> {
              showEntryDialog(entry, index);
              return true;
            });
        entriesCategory.addPreference(entryPreference);
      }
    }
    entriesCategory.setEnabled(dictionaryEnabled);
    if (addPreference != null) {
      addPreference.setEnabled(dictionaryEnabled);
    }
  }

  /**
   * Shows the add dialog (when {@code existing} is null) or the edit dialog for the entry at
   * {@code index}. The edit dialog adds a Delete button.
   */
  private void showEntryDialog(@Nullable Entry existing, int index) {
    if (context == null || getActivity() == null) {
      return;
    }
    View dialogView =
        LayoutInflater.from(context).inflate(R.layout.pronunciation_entry_dialog, null);
    EditText wordEdit = dialogView.findViewById(R.id.pronunciation_dialog_word_edit);
    EditText pronunciationEdit =
        dialogView.findViewById(R.id.pronunciation_dialog_pronunciation_edit);
    if (existing != null) {
      wordEdit.setText(existing.word);
      pronunciationEdit.setText(existing.pronunciation);
    }

    A11yAlertDialogWrapper.Builder builder =
        A11yAlertDialogWrapper.materialDialogBuilder(
                context, getActivity().getSupportFragmentManager())
            .setTitle(
                (existing == null)
                    ? R.string.title_harold_pronunciation_add_dialog
                    : R.string.title_harold_pronunciation_edit_dialog)
            .setView(dialogView)
            .setNegativeButton(android.R.string.cancel, null)
            // The positive button's real handler is installed after show(), below, so that
            // invalid input can keep the dialog open with an error on the empty field
            // instead of silently discarding the entry.
            .setPositiveButton(R.string.button_harold_pronunciation_save, null);
    if (existing != null) {
      builder.setNeutralButton(
          R.string.button_harold_pronunciation_delete,
          (dialog, which) -> deleteEntry(index));
    }
    A11yAlertDialogWrapper dialog = builder.create();
    dialog.show();
    Button saveButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
    if (saveButton != null) {
      saveButton.setOnClickListener(
          view -> {
            if (saveEntryFromDialog(wordEdit, pronunciationEdit, index)) {
              dialog.dismiss();
            }
          });
    }
  }

  /**
   * Validates the dialog fields and stores the entry.
   *
   * @return true when the entry was saved and the dialog may close; false when a field is
   *     empty, in which case the empty field carries an error and the dialog stays open
   */
  private boolean saveEntryFromDialog(
      EditText wordEdit, EditText pronunciationEdit, int index) {
    if (context == null) {
      return false;
    }
    String word = wordEdit.getText().toString().trim();
    String pronunciation = pronunciationEdit.getText().toString().trim();
    boolean valid = true;
    if (word.isEmpty()) {
      wordEdit.setError(getString(R.string.error_harold_pronunciation_empty_word));
      valid = false;
    }
    if (pronunciation.isEmpty()) {
      pronunciationEdit.setError(
          getString(R.string.error_harold_pronunciation_empty_pronunciation));
      valid = false;
    }
    if (!valid) {
      return false;
    }

    List<Entry> entries = new ArrayList<>(PronunciationDictionary.loadEntries(context));
    if (index >= 0 && index < entries.size()) {
      entries.remove(index);
    }
    // Re-typing an existing word with different capitalization replaces that entry rather
    // than duplicating it; the engine de-duplicates the same way, so what the user sees in
    // this list is exactly what the dictionary holds.
    entries.removeIf(entry -> entry.word.equalsIgnoreCase(word));
    Entry saved = new Entry(word, pronunciation);
    if (index >= 0) {
      entries.add(Math.min(index, entries.size()), saved);
    } else {
      entries.add(saved);
    }
    PronunciationDictionary.saveEntries(context, entries);
    refreshEntries(enabledSwitch == null || enabledSwitch.isChecked());
    return true;
  }

  private void deleteEntry(int index) {
    if (context == null) {
      return;
    }
    List<Entry> entries = new ArrayList<>(PronunciationDictionary.loadEntries(context));
    if (index < 0 || index >= entries.size()) {
      return;
    }
    entries.remove(index);
    PronunciationDictionary.saveEntries(context, entries);
    refreshEntries(enabledSwitch == null || enabledSwitch.isChecked());
  }
}
