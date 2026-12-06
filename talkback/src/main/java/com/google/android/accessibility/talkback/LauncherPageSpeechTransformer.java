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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * HAROLD (D-36): rewrites a standalone stock launcher page announcement — "Home screen
 * 1 of 2" — to Harold's designed form, "Launcher, window 1 of 2", at the speech choke
 * point.
 *
 * <p>Why this stage exists alongside the package-gated composition in {@code
 * AccessibilityEventFeedbackUtils.getPagerIndexCount}: the launcher also announces page
 * changes through {@code announceForAccessibility}, whose text reaches speech verbatim
 * as a standalone utterance (the TYPE_ANNOUNCEMENT route) and crosses no compositor seam
 * where a package gate could be applied. This stage is the backstop for that route; the
 * gated composition is the primary fix for the scroll-event route.
 *
 * <p>The bound is a whole-utterance anchored pattern, the same fail-open,
 * standalone-utterance-only discipline as {@link ShadeTitleSpeechTransformer}: the
 * utterance, trimmed, case-insensitively, and ignoring one trailing period, must be
 * exactly "Home screen N of M" (comma after "screen" optional) with digits for N and M,
 * and nothing else. Prose that merely contains the words never full-matches, and the
 * primary fix's own output ("Launcher, window 1 of 2") does not match, so the two fixes
 * cannot double-correct. Digits only, by design: the pre-TTS text carries digits (the
 * TTS renders them as words), so a spelled-out variant fails open rather than matching
 * loosely.
 *
 * <p>Stated limitation (per the D-36 audit): this seam sees text only — no package, no
 * event — so any app that speaks an entire utterance of exactly this shape gets it
 * renamed. That shape is a launcher page description by construction; the package-gated
 * composition carries the strict gate, and this stage exists only because the
 * announcement route offers no seam with one.
 */
public final class LauncherPageSpeechTransformer implements SpeechTextTransformer {

  private static final Pattern HOME_SCREEN_PAGE_PATTERN =
      Pattern.compile("home screen[,\\s]+(\\d+)\\s+of\\s+(\\d+)", Pattern.CASE_INSENSITIVE);

  private static final String HAROLD_LAUNCHER_PAGE_FORMAT = "Launcher, window %1$s of %2$s";

  @Override
  public @Nullable CharSequence transform(CharSequence text) {
    String utterance = text.toString().trim();
    // The reported utterance may carry sentence punctuation ("Home screen 1 of 2.");
    // ignore exactly one trailing period before judging the match.
    if (utterance.endsWith(".")) {
      utterance = utterance.substring(0, utterance.length() - 1).trim();
    }
    Matcher matcher = HOME_SCREEN_PAGE_PATTERN.matcher(utterance);
    if (matcher.matches()) {
      return String.format(HAROLD_LAUNCHER_PAGE_FORMAT, matcher.group(1), matcher.group(2));
    }
    return text;
  }
}
