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

import com.google.android.accessibility.talkback.R;

/**
 * HAROLD (layer 4, Batch I): host page for the two recognition rotor pages (plan section 4.1
 * #10). The main settings page's "Harold Recognition" row lands here; the rows themselves are
 * Batch D's, reusing the same link keys and RecognitionRotorFragment kind extras as the Rotor
 * page's rows.
 */
public class HaroldRecognitionFragment extends TalkbackBaseFragment {

  public HaroldRecognitionFragment() {
    super(R.xml.harold_recognition_preferences);
  }

  @Override
  public CharSequence getTitle() {
    return getText(R.string.title_harold_recognition);
  }
}
