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

import android.content.Context;
import com.google.android.accessibility.talkback.monitor.BatteryMonitor;
import com.google.android.accessibility.utils.output.SpeechTextTransformer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * HAROLD (D-30, round 2): rewrites a standalone stock SystemUI battery utterance —
 * "Battery 87%", optionally with the charging tail ", charging" — to Harold's own
 * battery sentence ("Battery power 87%." / "Battery level 87%.", per the user's
 * phrasing choice) at the speech choke point.
 *
 * <p>Why this stage replaces the round-1 fix: that fix substituted the label inside
 * {@code NodeVariables}, which belongs to the compositor's ParseTree/JSON engine —
 * an engine the shipped build never runs ({@code Compositor.USE_LEGACY_COMPOSITOR_JSON}
 * is false), so the substitution could never execute, and its view-id gate compared
 * the fully-qualified resource name against the short readable form returned by
 * {@code AccessibilityNodeInfoUtils.getViewIdText}, so it could not have passed for
 * any node anyway. Every utterance, from any composition path, crosses the speech
 * controller exactly once, so a substitution here is route-proof — the same route
 * the D-34 shade-title and D-36 launcher-page stages proved on device.
 *
 * <p>The bound is a whole-utterance anchored pattern, the same fail-open,
 * standalone-utterance-only discipline as {@link ShadeTitleSpeechTransformer} and
 * {@link LauncherPageSpeechTransformer}: the utterance, trimmed, case-insensitively,
 * and ignoring one trailing period, must be exactly the stock shape with digits for
 * the percentage, and nothing else. Prose that merely contains the shape never
 * full-matches and is spoken untouched. Digits only, by design: the pre-TTS text
 * carries digits and the % glyph (the TTS spells them at synthesis), so a
 * spelled-out variant fails open rather than matching loosely.
 *
 * <p>The percentage is parsed from the utterance itself — the number SystemUI put
 * on the item being read, at the moment it is read — never from a cached monitor
 * value; an unparseable or out-of-range number returns the original text. The
 * replacement is {@link BatteryMonitor#batterySentence}, the single phrasing
 * resolver the service-start and charger lines already speak through {@code
 * Mappers}, so the status bar can never drift from them. Harold's own battery
 * sentences cannot match the pattern (a word intervenes between "Battery" and the
 * digits), so the stage is idempotent, including across the speak/cache pair.
 *
 * <p>Stated limitation (per the D-30 round-2 audit): this seam sees text only — no
 * package, no node — so any app that speaks an entire utterance of exactly this
 * shape gets it rewritten. That shape is a battery-level indicator by construction,
 * and Harold's sentence is the reading wanted for a battery level; notification
 * readings cannot produce it, since they compose app name plus content, never a
 * bare stock shape.
 */
public final class BatterySpeechTransformer implements SpeechTextTransformer {

  // Stock SystemUI status-bar battery shape: "Battery 87%", optionally with the
  // charging tail ", charging". Digits only — the pre-TTS text carries digits and
  // the % glyph (the TTS spells them at synthesis), so a spelled-out variant fails
  // open rather than matching loosely (the D-36 discipline).
  private static final Pattern SYSTEM_UI_BATTERY_PATTERN =
      Pattern.compile(
          "battery\\s+(\\d{1,3})\\s*%(?:\\s*,\\s*charging)?", Pattern.CASE_INSENSITIVE);

  // "Battery 100%, charging" is 22 chars; the cap keeps the per-utterance cost at a
  // length check for the overwhelming majority of speech (the SpeechTextTransformer
  // contract: cheap, on every utterance).
  private static final int MAX_UTTERANCE_LENGTH = 40;

  private final Context context;

  public BatterySpeechTransformer(Context context) {
    this.context = context;
  }

  @Override
  public @Nullable CharSequence transform(CharSequence text) {
    String utterance = text.toString().trim();
    // House normalization (D-34/D-36): a composed utterance may carry one trailing
    // period ("Notification shade." did); ignore exactly one.
    if (utterance.endsWith(".")) {
      utterance = utterance.substring(0, utterance.length() - 1).trim();
    }
    if (utterance.length() > MAX_UTTERANCE_LENGTH) {
      return text;
    }
    Matcher matcher = SYSTEM_UI_BATTERY_PATTERN.matcher(utterance);
    if (!matcher.matches()) {
      return text;
    }
    final int percent;
    try {
      percent = Integer.parseInt(matcher.group(1));
    } catch (NumberFormatException e) {
      return text; // Unreachable for \d{1,3}; fail open regardless.
    }
    if (percent < 0 || percent > 100) {
      return text; // Not a plausible battery level; do not invent a sentence.
    }
    return BatteryMonitor.batterySentence(context, percent);
  }
}
