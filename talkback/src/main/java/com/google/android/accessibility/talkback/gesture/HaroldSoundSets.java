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

package com.google.android.accessibility.talkback.gesture;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.RawRes;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.utils.SharedPreferencesUtils;

/**
 * HAROLD (Decisions 20 and 24; design: fix-17 AUDIT.md item 4(b), extended by
 * AUDIT-D16-VOICEOVER §6): per-style sound sets, resolved semantically.
 *
 * <p>Harold's earcons used to be literal {@code R.raw.*} ids at ~40 call sites, in every
 * gesture style — so selecting VoiceOver Familiar changed the gestures but kept TalkBack's
 * voice. This resolver is the one place a sound is chosen: a call site names the {@link
 * SoundEvent} it is announcing (and, for earcon sites, the literal it would have played
 * before Harold), and gets back the active style's sound for that event.
 *
 * <p>The active set is resolved from the <b>recorded</b> preset preference ({@code
 * pref_harold_gesture_preset_key}) — the same read the Decision 23 battery-phrasing
 * derivation performs, and the value the D-40 fix makes authoritative: VoiceOver Familiar
 * → VOICEOVER, TalkBack Familiar → TALKBACK, Harold Hybrid and Custom → HYBRID.
 *
 * <p>The VOICEOVER set is complete for every constant-use event: eight {@code
 * harold_vo_*} assets. NOTE (Stage J staging): the asset FILES are Stage K's
 * deliverable and are NOT staged with this class — James rejected the 1.8
 * synthesized approximations post-1.8 ("absolute ass") and ruled (2026-12-04)
 * that the actual VoiceOver sound files be sourced and used. This class only
 * names the same res/raw ids ({@code harold_vo_lock} etc.); Stage K supplies
 * the files behind them. Under VoiceOver Familiar no TalkBack sound plays for
 * a covered event. The TALKBACK set is the base sounds exactly
 * as they ship (that <i>is</i> the TalkBack set; no new assets), and the HYBRID set keeps
 * 4(b)'s design (base sounds; the scroll tone Harold already ships; the lock beep
 * borrowed from the base).
 *
 * <p>Fallback discipline — a failure never produces a wrong sound:
 *
 * <ul>
 *   <li>The two-argument form serves the lock/unlock chooser in {@code
 *       KeyguardLockMonitor}: 0 means "no set sound for this event" and selects the
 *       speech line ("Screen locked." / "Screen unlocked."), which is also where any
 *       resolution failure lands.
 *   <li>The three-argument form serves interposed earcon sites: the caller passes the
 *       literal it plays today, and that literal is the result whenever the active set
 *       has no distinct sound for the event (every non-scroll event under TALKBACK and
 *       HYBRID) and on any failure — so other styles stay bit-for-bit today's behavior.
 * </ul>
 *
 * <p>Known leaks, named in the audit and not hidden here: the utils-module {@code
 * FeedbackController} window-state playback cannot be reached from this module (the
 * PAGE_CHANGE interposition covers the talkback-module site only), and the routine
 * action-completion tail (~21 {@code R.raw.complete} sites) keeps the base sound in
 * every style in v1 — the playback choke a translation would need straddles the utils
 * boundary and did not pin inside this module (AUDIT-D16-VOICEOVER §6.4 spike outcome).
 * The one completion sound that <i>is</i> covered is the gesture failure tail
 * (BOUNDARY), interposed at its site in {@code GestureController}.
 */
public final class HaroldSoundSets {

  /** The events a call site can ask a sound for. */
  public enum SoundEvent {
    LOCK,
    UNLOCK,
    SCROLL,
    FOCUS,
    ACTIVATE,
    LONG_PRESS,
    PAGE_CHANGE,
    BOUNDARY,
    ROTOR_TICK
  }

  private enum SoundSet {
    TALKBACK,
    VOICEOVER,
    HYBRID
  }

  private HaroldSoundSets() {}

  /**
   * The active set's sound for {@code event}, or 0 when the set has none — the form the
   * lock/unlock chooser uses, where 0 selects the speech fallback.
   */
  public static @RawRes int soundFor(Context context, SoundEvent event) {
    return soundFor(context, event, /* fallbackRes= */ 0);
  }

  /**
   * The active set's sound for {@code event}; {@code fallbackRes} — the call site's own
   * pre-Harold literal — is returned whenever the active set keeps the base sound for
   * this event, and on any resolution failure.
   */
  public static @RawRes int soundFor(
      Context context, SoundEvent event, @RawRes int fallbackRes) {
    try {
      switch (activeSet(context)) {
        case VOICEOVER:
          return voiceoverSound(event);
        case TALKBACK:
          return talkbackSound(event, fallbackRes);
        case HYBRID:
        default:
          return hybridSound(event, fallbackRes);
      }
    } catch (Exception e) {
      // Fail safe: the chooser falls back to speech (fallback 0), an earcon site to the
      // literal it has always played. Never a wrong sound.
      return fallbackRes;
    }
  }

  /** Resolves the active set from the recorded preset preference. */
  private static SoundSet activeSet(Context context) {
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    String preset =
        SharedPreferencesUtils.getStringPref(
            prefs,
            context.getResources(),
            R.string.pref_harold_gesture_preset_key,
            R.string.pref_harold_gesture_preset_default);
    if (context.getString(R.string.pref_harold_gesture_preset_value_voiceover).equals(preset)) {
      return SoundSet.VOICEOVER;
    }
    if (context.getString(R.string.pref_harold_gesture_preset_value_talkback).equals(preset)) {
      return SoundSet.TALKBACK;
    }
    // Hybrid, Custom, and anything unrecognized resolve to the HYBRID set (4(b)'s rule:
    // a Custom user gets Hybrid sounds unless they select a named preset).
    return SoundSet.HYBRID;
  }

  /**
   * The VOICEOVER column: a synthesized VoiceOver-style asset for every event. No base
   * sound appears here — under VoiceOver Familiar, TalkBack's voice is gone (Decision
   * 24). LONG_PRESS has its own asset: the real iOS 26 VoiceOver "Drill" earcon, which
   * James identified by ear from his reference recordings on 2026-12-05 as the
   * double-tap-and-hold (press and hold) sound.
   */
  private static @RawRes int voiceoverSound(SoundEvent event) {
    switch (event) {
      case LOCK:
        return R.raw.harold_vo_lock;
      case UNLOCK:
        return R.raw.harold_vo_unlock;
      case SCROLL:
        return R.raw.harold_vo_scroll;
      case FOCUS:
        return R.raw.harold_vo_focus;
      case ACTIVATE:
        return R.raw.harold_vo_activate;
      case LONG_PRESS:
        return R.raw.harold_vo_long_press;
      case PAGE_CHANGE:
        return R.raw.harold_vo_page;
      case BOUNDARY:
        return R.raw.harold_vo_boundary;
      case ROTOR_TICK:
        return R.raw.harold_vo_rotor;
      default:
        return 0;
    }
  }

  /**
   * The TALKBACK column (4(b)'s table): the base's own sounds for the three original
   * events — the lock beep, no unlock sound at all (speech carries the unlock, which is
   * TalkBack's own behavior), and the base scroll tone at both scroll sites so the two
   * paths can never disagree. Every other event keeps the call site's literal.
   */
  private static @RawRes int talkbackSound(SoundEvent event, @RawRes int fallbackRes) {
    switch (event) {
      case LOCK:
        return R.raw.volume_beep;
      case UNLOCK:
        return 0;
      case SCROLL:
        return R.raw.scroll_tone;
      default:
        return fallbackRes;
    }
  }

  /**
   * The HYBRID column (4(b)'s table): the lock beep borrowed from the base, no unlock
   * sound (speech, as TalkBack style), and Harold's own scroll tone at both scroll
   * sites. Every other event keeps the call site's literal.
   */
  private static @RawRes int hybridSound(SoundEvent event, @RawRes int fallbackRes) {
    switch (event) {
      case LOCK:
        return R.raw.volume_beep;
      case UNLOCK:
        return 0;
      case SCROLL:
        return R.raw.harold_scroll;
      default:
        return fallbackRes;
    }
  }
}
