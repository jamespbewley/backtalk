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

package com.google.android.accessibility.talkback.monitor;

import static androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED;
import static com.google.android.accessibility.utils.Performance.EVENT_ID_UNTRACKED;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.google.android.accessibility.talkback.Feedback;
import com.google.android.accessibility.talkback.Pipeline.FeedbackReturner;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.TalkBackService;
import com.google.android.accessibility.talkback.gesture.HaroldSoundSets;
import com.google.android.accessibility.talkback.gesture.HaroldSoundSets.SoundEvent;
import com.google.android.accessibility.utils.SharedPreferencesUtils;
import com.google.android.accessibility.utils.output.FeedbackItem;
import com.google.android.accessibility.utils.output.SpeechController;
import com.google.android.accessibility.utils.output.SpeechController.SpeakOptions;
import com.google.android.libraries.accessibility.utils.log.LogUtils;

/**
 * HAROLD: announces "Screen locked" when the keyguard actually engages and "Screen unlocked"
 * on the real locked-to-unlocked transition (James, 2026-12-02).
 *
 * <p>Why this does not use {@code KeyguardManager.KeyguardLockedStateListener}: registering
 * that listener requires {@code android.permission.SUBSCRIBE_TO_KEYGUARD_LOCKED_STATE}, whose
 * protection level is {@code signature|module|role}. An app signed with a user's own key can
 * never hold it, so registration throws {@code SecurityException} on every install like
 * Harold's. The first version of this monitor made exactly that call inside a try/catch, the
 * catch swallowed the exception, and the monitor was silently dead on device — neither
 * announcement ever fired. (Verified against the API reference and the AOSP framework
 * manifest, 2026-12-03.)
 *
 * <p>Mechanism instead — plain broadcasts any app may receive, plus a deterministic
 * hand-off between the two service-owned monitors (D-38): on {@code ACTION_SCREEN_OFF}, a
 * fast ladder polls {@link KeyguardManager#isKeyguardLocked()} (first check ~150 ms, then
 * ~250 ms cadence for the first few seconds, backing off to ~2 s cadence for up to five
 * minutes — round 2, so real "automatically lock" delays are spanned), and {@code
 * RingerModeAndScreenMonitor}'s
 * background screen-off handler calls {@link #onScreenOffQueuesCleared()} immediately after
 * its {@code clearQueues()} — so the first engagement check runs post-clear by
 * construction, not by a racy settle delay (the earlier 600 ms delay let a fingerprint
 * user's ordinary lock-wake cycle outrun the announcement entirely: any {@code
 * ACTION_SCREEN_ON} cancelled the watch before its first check ever ran). The line is
 * announced on OBSERVED engagement, tracked by {@code announcedForThisEngagement}
 * separately from the lock state: a screen-on by itself cancels nothing, and an engagement
 * that was never announced is announced at wake if the keyguard is up — or re-offered at
 * the next screen-off (round 2) — and the line itself is queued uninterruptible by new
 * speech, the mode "Screen unlocked." already used, so the speech queue cannot flush it
 * unheard; silence is reserved for an engagement that has already ended ({@code
 * ACTION_USER_PRESENT} arrived first). On
 * screen-on the lock state is re-synced from {@code isKeyguardLocked()} in both directions,
 * so a missed unlock broadcast cannot wedge later announcements. On {@code
 * ACTION_USER_PRESENT} — the real locked-to-unlocked transition — speak "Screen unlocked."
 * if a lock engagement was observed (or seeded) beforehand. The base's own copy of the
 * unlock announcement in {@code RingerModeAndScreenMonitor} is suppressed via {@code
 * setSuppressDeviceUnlockedSpeech} so the line is never spoken twice.
 *
 * <p>Lock and unlock feedback is CHOSEN here, once (Decisions 20/24, VO-3): this monitor
 * is the single chooser for both transitions. When sound feedback is on and the active
 * style's sound set has a sound for the event ({@link HaroldSoundSets}), the sound plays
 * INSTEAD of the speech line; otherwise "Screen locked." / "Screen unlocked." speak
 * exactly as they always have — the speech lines are the fallback, never removed. {@code
 * RingerModeAndScreenMonitor}'s screen-off beep retired into this choice, so a lock can
 * never produce beep + set sound + speech.
 *
 * <p>Known limit: a keyguard that engages later than the (now five-minute) check window
 * after screen-off is still missed by the ladder, though a later wake to that lock screen
 * announces the engagement then (it was never announced and has not ended). And if the
 * keyguard never engages at all (Smart Lock holding the device unlocked), there is no
 * lock to announce and the line correctly does not speak.
 *
 * <p>Also speaks Harold's fingerprint sensor location guidance when the lock screen is
 * ACTIVE — on every wake that lands on the keyguard (James's D-33 ruling: the guidance
 * belongs to the moment the user is about to reach for the sensor, not to the moment the
 * screen locks) — with a settings off switch, on devices with a known in-screen sensor —
 * see {@link FingerprintSensorGuide}.
 *
 * <p>Stability rule: every callback is wrapped so a failure logs and skips; this monitor can
 * never block the accessibility event pipeline.
 */
public class KeyguardLockMonitor {
  private static final String TAG = "KeyguardLockMonitor";

  // Delay before the first isKeyguardLocked() check after screen-off. D-38: the ladder is
  // only a backstop now — the deterministic first check is RingerModeAndScreenMonitor's
  // post-clearQueues() callback — so it runs fast (~150 ms) instead of the old 600 ms
  // settle delay, which existed solely to outwait that queue clear and let fast
  // fingerprint lock cycles slip past unannounced.
  private static final long FIRST_CHECK_DELAY_MS = 150;
  // Re-check cadence while no engagement has been observed yet (covers the system's
  // "lock after screen off" delay settings). D-38: tightened from 2000 ms to ~250 ms so a
  // late-engaging keyguard is caught promptly, inside the same window as before.
  private static final long RECHECK_INTERVAL_MS = 250;
  // D-38 round 2: how long the ladder keeps the fast (~250 ms) cadence before backing
  // off. Prompt engagements — the ordinary case — are caught inside this phase.
  private static final long FAST_RECHECK_PHASE_MS = 5000;
  // D-38 round 2: cadence after the fast phase, while the ladder watches for a
  // late-engaging keyguard (realistic "automatically lock" delays run from seconds to
  // a couple of minutes). A 2 s poll on a sleeping screen costs negligibly.
  private static final long SLOW_RECHECK_INTERVAL_MS = 2000;
  // Total window after screen-off during which engagement is watched for. D-38 round 2:
  // extended from 30 s to 5 minutes so the backoff ladder spans real lock delays;
  // beyond the window, the wake observation remains the guarantee (an engagement still
  // current at the next wake is announced then — see onScreenOn()).
  private static final long CHECK_WINDOW_MS = 300000;

  private final TalkBackService service;
  private final FeedbackReturner pipeline;
  private final KeyguardManager keyguardManager;
  private final Handler handler = new Handler(Looper.getMainLooper());

  private boolean started = false;
  // The lock state as last observed, so only transitions speak. Seeded silently at start:
  // at cold boot the device *starts* locked (a state, not a transition), and "Screen locked"
  // must not race "Harold starting". The seed does count as a known locked state for the
  // unlock side: the first real unlock after boot is a real transition and is announced.
  private boolean lastKnownLocked = false;

  // D-38: whether "Screen locked." has been announced for the current engagement. Tracked
  // separately from lastKnownLocked: the state can be seeded or observed silently (service
  // start, screen-on re-sync) before the announcement has had its chance, and a screen-on
  // must never cancel an announcement that is still owed. Reset only when the engagement
  // ends — ACTION_USER_PRESENT, or a screen-on re-sync that finds the keyguard unlocked.
  private boolean announcedForThisEngagement = false;

  @Nullable private BroadcastReceiver receiver;
  private boolean checkingForLock = false;
  private long screenOffTimeMs = 0;

  private final Runnable lockCheckRunnable =
      new Runnable() {
        @Override
        public void run() {
          checkForLockEngagement();
        }
      };

  public KeyguardLockMonitor(TalkBackService service, FeedbackReturner pipeline) {
    this.service = service;
    this.pipeline = pipeline;
    this.keyguardManager = (KeyguardManager) service.getSystemService(Context.KEYGUARD_SERVICE);
  }

  public void startMonitoring() {
    if (started || keyguardManager == null) {
      return;
    }
    started = true;
    try {
      lastKnownLocked = keyguardManager.isKeyguardLocked();
      // HAROLD (D-33): if the service (re)starts while the device is already sitting at an
      // active lock screen, no ACTION_SCREEN_ON will arrive until the next sleep/wake
      // cycle — fire the fingerprint guidance once now, through the same gates.
      PowerManager powerManager =
          (PowerManager) service.getSystemService(Context.POWER_SERVICE);
      if (powerManager != null && powerManager.isInteractive() && lastKnownLocked) {
        announceFingerprintGuidance();
      }
      receiver =
          new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
              if (intent == null || intent.getAction() == null) {
                return;
              }
              switch (intent.getAction()) {
                case Intent.ACTION_SCREEN_OFF -> onScreenOff();
                case Intent.ACTION_SCREEN_ON -> onScreenOn();
                case Intent.ACTION_USER_PRESENT -> onUserPresent();
                default -> {}
              }
            }
          };
      IntentFilter filter = new IntentFilter();
      filter.addAction(Intent.ACTION_SCREEN_OFF);
      filter.addAction(Intent.ACTION_SCREEN_ON);
      filter.addAction(Intent.ACTION_USER_PRESENT);
      ContextCompat.registerReceiver(service, receiver, filter, RECEIVER_NOT_EXPORTED);
    } catch (Exception e) {
      LogUtils.w(TAG, "Unable to start the keyguard lock monitor: %s", e);
    }
  }

  public void stopMonitoring() {
    if (!started) {
      return;
    }
    started = false;
    cancelLockChecks();
    try {
      if (receiver != null) {
        service.unregisterReceiver(receiver);
        receiver = null;
      }
    } catch (Exception e) {
      LogUtils.w(TAG, "Unable to stop the keyguard lock monitor: %s", e);
    }
  }

  private void onScreenOff() {
    try {
      if (lastKnownLocked && announcedForThisEngagement) {
        // Same engagement, already announced: nothing is owed.
        return;
      }
      if (lastKnownLocked) {
        // D-38 round 2: this engagement was observed but never announced — its queued
        // item was killed before it could speak (a queue clear is the one killer left
        // once the line is unflushable). Every screen-off is a fresh chance to announce
        // an engagement that is still owed. Re-check the keyguard live first: if it is
        // still engaged, announce now; if it has actually disengaged (its unlock
        // broadcast was missed), heal the state instead and let the ladder below watch
        // for the next engagement — the self-heal applied on the off side too.
        if (keyguardManager != null && keyguardManager.isKeyguardLocked()) {
          observeLockEngagement();
          return;
        }
        lastKnownLocked = false;
        announcedForThisEngagement = false;
      }
      checkingForLock = true;
      screenOffTimeMs = SystemClock.uptimeMillis();
      handler.removeCallbacks(lockCheckRunnable);
      handler.postDelayed(lockCheckRunnable, FIRST_CHECK_DELAY_MS);
    } catch (Exception e) {
      LogUtils.w(TAG, "Unable to schedule the lock check: %s", e);
    }
  }

  /**
   * HAROLD (D-38): called by {@code RingerModeAndScreenMonitor}'s background screen-off
   * handler immediately after it runs {@code TalkBackService.clearQueues()}. This is the
   * deterministic first engagement check: post-clear by construction, so the lock line
   * queued here cannot be wiped by that clear (the race the old 600 ms settle delay was
   * guessing around). The work is posted to this monitor's main-thread handler to keep
   * every state transition and utterance on the one thread the broadcasts already use;
   * the post itself is enqueued only after the clear has run to completion. Fail-open:
   * fully wrapped, and a failure here leaves the fast ladder (armed at screen-off) as the
   * backstop.
   */
  public void onScreenOffQueuesCleared() {
    handler.post(
        () -> {
          try {
            if (keyguardManager == null || !keyguardManager.isKeyguardLocked()) {
              // Not engaged yet (lock-delay settings): the ladder keeps watching.
              return;
            }
            // Engaged: the ladder's purpose is spent.
            cancelLockChecks();
            observeLockEngagement();
          } catch (Exception e) {
            LogUtils.w(TAG, "Unable to handle the queues-cleared callback: %s", e);
          }
        });
  }

  /**
   * HAROLD (D-33 + D-38): the screen has come on. Two jobs, in order:
   *
   * <p>(D-38) Re-sync the lock state from {@code isKeyguardLocked()} in BOTH directions.
   * If the keyguard is up, this wake is an observation of the engagement: if it was never
   * announced, "Screen locked." is spoken now — a screen-on no longer cancels an owed
   * announcement (the pre-D-38 behavior, cancelling the watch here, is what silenced fast
   * fingerprint lock cycles). If the keyguard is NOT up, any known engagement has ended
   * (its unlock broadcast was missed or raced), so the state and the announced flag are
   * cleared — the bookkeeping heals itself and cannot wedge later announcements.
   *
   * <p>(D-33) If the keyguard is showing, the lock screen is active — the moment the
   * fingerprint guidance belongs to (James's ruling). There is no once-per-lock-session
   * latch: every wake to the lock screen speaks it again, because every wake is a fresh
   * occasion on which the user is about to hunt for the sensor by touch. If the keyguard
   * is not locked (Smart Lock, already unlocked), no lock screen is active and the
   * guidance stays silent.
   */
  private void onScreenOn() {
    try {
      if (keyguardManager == null) {
        return;
      }
      if (!keyguardManager.isKeyguardLocked()) {
        // Self-healing re-sync: an ended engagement is an ended engagement, even if its
        // ACTION_USER_PRESENT never landed.
        lastKnownLocked = false;
        announcedForThisEngagement = false;
        return;
      }
      // Observing the engagement here also repairs engagements the screen-off watch
      // missed (late-engaging keyguard, expired watch window), so the matching "Screen
      // unlocked." still fires on the unlock side.
      observeLockEngagement();
      announceFingerprintGuidance();
    } catch (Exception e) {
      LogUtils.w(TAG, "Unable to handle the screen-on event: %s", e);
    }
  }

  private void checkForLockEngagement() {
    try {
      if (!checkingForLock || keyguardManager == null) {
        return;
      }
      if (keyguardManager.isKeyguardLocked()) {
        checkingForLock = false;
        observeLockEngagement();
        return;
      }
      long elapsedMs = SystemClock.uptimeMillis() - screenOffTimeMs;
      if (elapsedMs < CHECK_WINDOW_MS) {
        // Fast cadence while a prompt engagement is still likely, then back off for
        // the long watch (D-38 round 2).
        handler.postDelayed(
            lockCheckRunnable,
            elapsedMs < FAST_RECHECK_PHASE_MS ? RECHECK_INTERVAL_MS : SLOW_RECHECK_INTERVAL_MS);
      } else {
        checkingForLock = false;
      }
    } catch (Exception e) {
      checkingForLock = false;
      LogUtils.w(TAG, "Unable to check the keyguard state: %s", e);
    }
  }

  private void cancelLockChecks() {
    checkingForLock = false;
    handler.removeCallbacks(lockCheckRunnable);
  }

  /**
   * HAROLD (D-38): records an observed keyguard engagement and announces it — exactly
   * once per engagement. Callers (the post-clear callback, the ladder, the screen-on
   * re-sync) invoke this only when {@code isKeyguardLocked()} is true at that moment, so
   * an engagement that has already ended is never announced after the fact. The
   * announcement is the single choice described in the class doc: the set's lock sound,
   * or the single existing speech call — "Screen locked.", nothing appended (James's
   * requirement); the fingerprint guidance is NOT spoken here (it belongs to the
   * lock-screen-active moment, see {@link #onScreenOn()}).
   */
  private void observeLockEngagement() {
    try {
      lastKnownLocked = true;
      if (announcedForThisEngagement) {
        return;
      }
      announcedForThisEngagement = true;
      // HAROLD (Decisions 20/24, VO-3): the single lock choice — sounds on and the
      // active set has a lock sound → the sound plays instead of the speech line.
      // The engagement counts as announced either way: the user got lock feedback.
      int lockSound = lockFeedbackSound(SoundEvent.LOCK);
      if (lockSound != 0) {
        pipeline.returnFeedback(EVENT_ID_UNTRACKED, Feedback.sound(lockSound));
        return;
      }
      // D-38 round 2: the line is queued UNINTERRUPTIBLE BY NEW SPEECH — the same mode
      // "Screen unlocked." ships with below. As a plain INTERRUPT item it could be
      // flushed from the queue unheard by the wake storm (window/focus interrupts
      // arriving while an uninterruptible announcement held the floor), and this flag —
      // set at queue time — then sealed the loss for the whole engagement. Unflushable,
      // the line waits directly behind whatever is speaking and is heard next.
      SpeakOptions speakOptions =
          SpeakOptions.create()
              .setQueueMode(
                  SpeechController.QUEUE_MODE_INTERRUPT_AND_UNINTERRUPTIBLE_BY_NEW_SPEECH)
              .setFlags(FeedbackItem.FLAG_NO_HISTORY);
      pipeline.returnFeedback(
          EVENT_ID_UNTRACKED,
          Feedback.speech(service.getString(R.string.value_harold_screen_locked), speakOptions));
    } catch (Exception e) {
      LogUtils.w(TAG, "Unable to announce the lock: %s", e);
    }
  }

  private void onUserPresent() {
    try {
      cancelLockChecks();
      if (!lastKnownLocked) {
        // No lock engagement was observed (e.g. Smart Lock kept the device unlocked, or a
        // swipe-only keyguard): not a locked-to-unlocked transition, so stay silent —
        // James's rule is that "Screen unlocked" belongs to the real transition only.
        // The engagement (if any) has ended either way, so the announced flag resets
        // here too: nothing about it may be announced after this point.
        announcedForThisEngagement = false;
        return;
      }
      lastKnownLocked = false;
      announcedForThisEngagement = false;
      // HAROLD (Decisions 20/24, VO-3): the single unlock choice, mirroring the lock
      // side — sounds on and the set has an unlock sound (VoiceOver Familiar only;
      // TalkBack and Hybrid have none) → the sound plays instead of the speech line.
      int unlockSound = lockFeedbackSound(SoundEvent.UNLOCK);
      if (unlockSound != 0) {
        pipeline.returnFeedback(EVENT_ID_UNTRACKED, Feedback.sound(unlockSound));
        return;
      }
      // Same speech options the base used for this line, so it behaves identically in the
      // speech queue; the base's own copy is suppressed (see TalkBackService).
      SpeakOptions speakOptions =
          SpeakOptions.create()
              .setQueueMode(
                  SpeechController.QUEUE_MODE_INTERRUPT_AND_UNINTERRUPTIBLE_BY_NEW_SPEECH)
              .setFlags(FeedbackItem.FLAG_SKIP_DUPLICATE);
      pipeline.returnFeedback(
          EVENT_ID_UNTRACKED,
          Feedback.speech(service.getString(R.string.value_device_unlocked), speakOptions));
    } catch (Exception e) {
      LogUtils.w(TAG, "Unable to announce the unlock: %s", e);
    }
  }

  /**
   * HAROLD (Decisions 20/24, VO-3): the active sound set's sound for a lock/unlock
   * event, or 0 when the event must be spoken instead. Zero happens when sound feedback
   * is off ({@code pref_soundback_key}, read directly — the established pattern at the
   * sites that need it), when the set has no sound for the event (the TalkBack and
   * Hybrid unlock: speech carries it, which is the TalkBack behavior), and on any
   * failure — the speech lines are today's behavior and always the safe landing.
   */
  private int lockFeedbackSound(SoundEvent event) {
    try {
      SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(service);
      boolean soundsOn =
          SharedPreferencesUtils.getBooleanPref(
              prefs,
              service.getResources(),
              R.string.pref_soundback_key,
              R.bool.pref_soundback_default);
      if (!soundsOn) {
        return 0;
      }
      return HaroldSoundSets.soundFor(service, event);
    } catch (Exception e) {
      LogUtils.w(TAG, "Unable to resolve the lock feedback sound: %s", e);
      return 0;
    }
  }

  /**
   * HAROLD: tells the user where the in-screen fingerprint sensor is, when the lock screen
   * is active (James, D-33: on lock screen appearance — every wake to the keyguard — not at
   * the lock moment; settings off switch; known device families only). Queued, never
   * interrupting: at wake, the lock screen's own feedback goes first and this follows.
   */
  private void announceFingerprintGuidance() {
    try {
      if (!FingerprintSensorGuide.isEnabled(service)) {
        return;
      }
      int descriptionResId = FingerprintSensorGuide.descriptionResId(service);
      if (descriptionResId == 0) {
        return;
      }
      SpeakOptions speakOptions =
          SpeakOptions.create()
              .setQueueMode(SpeechController.QUEUE_MODE_QUEUE)
              .setFlags(FeedbackItem.FLAG_NO_HISTORY);
      pipeline.returnFeedback(
          EVENT_ID_UNTRACKED, Feedback.speech(service.getString(descriptionResId), speakOptions));
    } catch (Exception e) {
      LogUtils.w(TAG, "Unable to announce the fingerprint sensor location: %s", e);
    }
  }
}
