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

package com.google.android.accessibility.talkback;

import com.google.android.accessibility.utils.output.SpeechTextTransformer;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * HAROLD (D-34): rewrites a standalone stock shade title utterance to Harold's terminology
 * — "Notification Center" / "Control Center" — at the speech choke point.
 *
 * <p>Why this exists alongside the window-title remap in {@code WindowEventInterpreter}:
 * that remap covers titles that travel the window-title funnel, but a shade title can also
 * reach speech as a SystemUI announcement or as the shade root node's own label, routes no
 * window-title machinery touches (James's Pixel kept saying "Notification shade." in 1.6
 * for exactly that reason). Every utterance converges on the speech controller, so a
 * substitution here is route-proof.
 *
 * <p>The bound is whole-utterance equality: the utterance, trimmed, case-insensitively, and
 * ignoring one trailing period, must be exactly a stock shade title. Prose that merely
 * contains the words is untouched, and text and content-description slots are never opened
 * — this stage sees only fully composed speech, and only standalone titles match. The
 * title literals mirror the funnel's constants in {@code WindowEventInterpreter} (the same
 * bounded set: the exact stock titles plus the panel variants from the D-18 phrase
 * families).
 */
public final class ShadeTitleSpeechTransformer implements SpeechTextTransformer {

  private static final String STOCK_TITLE_NOTIFICATIONS = "Notifications";
  private static final String STOCK_TITLE_NOTIFICATION_SHADE = "Notification shade";
  private static final String STOCK_TITLE_NOTIFICATION_PANEL = "Notification panel";
  private static final String STOCK_TITLE_QUICK_SETTINGS = "Quick settings";
  private static final String STOCK_TITLE_QUICK_PANEL = "Quick panel";

  private static final String HAROLD_TITLE_NOTIFICATION_CENTER = "Notification Center";
  private static final String HAROLD_TITLE_CONTROL_CENTER = "Control Center";

  @Override
  public @Nullable CharSequence transform(CharSequence text) {
    String utterance = text.toString().trim();
    // The reported utterance carries sentence punctuation ("Notification shade."); ignore
    // exactly one trailing period before judging equality.
    if (utterance.endsWith(".")) {
      utterance = utterance.substring(0, utterance.length() - 1).trim();
    }
    if (utterance.equalsIgnoreCase(STOCK_TITLE_NOTIFICATIONS)
        || utterance.equalsIgnoreCase(STOCK_TITLE_NOTIFICATION_SHADE)
        || utterance.equalsIgnoreCase(STOCK_TITLE_NOTIFICATION_PANEL)) {
      return HAROLD_TITLE_NOTIFICATION_CENTER;
    }
    if (utterance.equalsIgnoreCase(STOCK_TITLE_QUICK_SETTINGS)
        || utterance.equalsIgnoreCase(STOCK_TITLE_QUICK_PANEL)) {
      return HAROLD_TITLE_CONTROL_CENTER;
    }
    return text;
  }
}
