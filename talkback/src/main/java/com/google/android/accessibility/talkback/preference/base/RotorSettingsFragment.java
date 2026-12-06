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

import com.google.android.accessibility.talkback.R;

/**
 * Harold's Rotor settings page (layer 4, Batch D), laid out after VoiceOver's Rotor page
 * (reference photos 1 and 38): Rotor Items, Live Recognition Rotor, and Image Recognition
 * Rotor sub-pages, then the Change Rotor with Item switch (default on) and the Use Edit
 * Rotor in Text Fields switch (default off).
 *
 * <p>The page is entirely declared in {@code rotor_preferences.xml}: the sub-page rows
 * carry their fragment targets, and the two switches persist through the preference
 * framework to the keys Batch E's rotor engine reads ({@code
 * pref_harold_change_rotor_with_item_key}, {@code pref_harold_use_edit_rotor_key}). The
 * photographed Edit Apps on Home Screen row is omitted — it has no Android equivalent
 * (plan §4.2, NOT-COVERED, Q14). The photographed Direct Touch Apps row is likewise
 * omitted in this stage; Batch O / Stage G restores it together with the Direct
 * Touch exit-on-leave switch and timeout list (Direct Touch spec §5.1–5.2).
 */
public class RotorSettingsFragment extends TalkbackBaseFragment {

  public RotorSettingsFragment() {
    super(R.xml.rotor_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(R.string.title_pref_harold_rotor);
  }
}
