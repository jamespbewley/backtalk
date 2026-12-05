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

package com.google.android.accessibility.utils.gestures;

import static android.util.Log.VERBOSE;
import static android.view.MotionEvent.INVALID_POINTER_ID;

import android.content.Context;
import android.graphics.PointF;
import android.os.Build;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import androidx.annotation.RequiresApi;
import com.google.android.accessibility.utils.Performance.EventId;

/**
 * HAROLD (layer 4, Batch F): matches the two-finger scrub — the VoiceOver "Z": with both
 * fingers down, sweep right, then down-left, then right again. It completes the moment
 * the third leg is established, fingers still down, and fires once per touch stream.
 *
 * <p>Legs are classified by net displacement from the leg's start point (not by sampled
 * path), which makes the classification immune to path jitter: a leg counts when the
 * centroid's displacement reaches the minimum leg length in the leg's direction, both
 * pointers are travelling in that direction, and the previous leg was confirmed before
 * the turn. The middle leg may run wide on one axis (pure left or pure down) without
 * failing; every other deviation cancels the matcher.
 *
 * <p>Fail-open discipline (plan risk R2 — false positives are the enemy): a third
 * finger, a lifting finger, a missed time window, or any deviation from the Z cancels
 * this matcher and leaves the stream to the other matchers. In particular, a plain
 * two-finger swipe can never complete the Z's second and third legs, so scrub cannot
 * steal a reading swipe. The matcher also does not CLAIM the stream (startGesture)
 * until the Z's first leg is confirmed (D-32): an early claim would latch the touch
 * monitor's gesture-started flag and suppress delegation of plain two-finger swipes —
 * on the lock screen, that delegation is the unlock.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
public class TwoFingerScrub extends GestureMatcher {

  // The Z's legs, in order.
  private static final int SEGMENT_RIGHT_FIRST = 0;
  private static final int SEGMENT_DOWN_LEFT = 1;
  private static final int SEGMENT_RIGHT_SECOND = 2;

  // Classified travel directions.
  private static final int DIRECTION_NONE = 0;
  private static final int DIRECTION_RIGHT = 1;
  private static final int DIRECTION_LEFT = 2;
  private static final int DIRECTION_DOWN = 3;
  private static final int DIRECTION_UP = 4;
  private static final int DIRECTION_DOWN_LEFT = 5;
  private static final int DIRECTION_DOWN_RIGHT = 6;
  private static final int DIRECTION_UP_LEFT = 7;
  private static final int DIRECTION_UP_RIGHT = 8;

  // Tuning constants, named for adjustment at the device gates (plan, Batch F).
  // A leg must travel at least this far to count as a leg.
  private static final float MIN_SEGMENT_LENGTH_CM = 1.0f;
  // A leg that travels farther than this without turning is not a Z leg: cancel.
  private static final float MAX_SEGMENT_LENGTH_CM = 5.0f;
  // The whole Z, from the second finger landing to the third leg, must fit in this
  // window: cancel.
  private static final long TOTAL_TIMEOUT_MS = 1500;
  // Samples are taken at most every quarter centimeter of centroid travel (the
  // MultiFingerSwipe sampling model).
  private static final float MIN_CM_BETWEEN_SAMPLES = 0.25f;

  private final int[] pointerIds = new int[2];
  // The position of each pointer at the start of the current leg.
  private final PointF[] segmentStartPositions = {new PointF(), new PointF()};
  // The most recent sampled position of each pointer.
  private final PointF[] currentPositions = {new PointF(), new PointF()};
  private final PointF segmentStartCentroid = new PointF();
  private final PointF lastSampleCentroid = new PointF();

  private int tapTimeout;
  private float minPixelsBetweenSamples;
  private float minSegmentLengthPx;
  private float maxSegmentLengthPx;

  private boolean tracking;
  private boolean gestureStarted;
  private boolean segmentConfirmed;
  private int currentSegment;
  private long firstDownTime;
  private long trackingStartTime;

  TwoFingerScrub(
      Context context,
      int gestureId,
      GestureMatcher.StateChangeListener listener,
      GestureMatcher.AnalyticsEventLogger logger) {
    super(gestureId, new Handler(context.getMainLooper()), listener, logger);
    initializeViewConfigurationParameters(context);
    clear();
  }

  @Override
  public void onConfigurationChanged(Context context) {
    initializeViewConfigurationParameters(context);
  }

  private void initializeViewConfigurationParameters(Context context) {
    DisplayMetrics displayMetrics = context.getResources().getDisplayMetrics();
    float pixelsPerCm = displayMetrics.xdpi / GestureUtils.CM_PER_INCH;
    minPixelsBetweenSamples = MIN_CM_BETWEEN_SAMPLES * pixelsPerCm;
    minSegmentLengthPx = MIN_SEGMENT_LENGTH_CM * pixelsPerCm;
    maxSegmentLengthPx = MAX_SEGMENT_LENGTH_CM * pixelsPerCm;
    tapTimeout = 2 * ViewConfiguration.getTapTimeout();
  }

  @Override
  public void clear() {
    pointerIds[0] = INVALID_POINTER_ID;
    pointerIds[1] = INVALID_POINTER_ID;
    tracking = false;
    gestureStarted = false;
    segmentConfirmed = false;
    currentSegment = SEGMENT_RIGHT_FIRST;
    firstDownTime = Long.MAX_VALUE;
    trackingStartTime = Long.MAX_VALUE;
    super.clear();
  }

  @Override
  protected void onDown(EventId eventId, MotionEvent event) {
    if (pointerIds[0] != INVALID_POINTER_ID) {
      // Inconsistent event stream.
      cancelGesture(event);
      return;
    }
    pointerIds[0] = event.getPointerId(event.getActionIndex());
    firstDownTime = event.getEventTime();
  }

  @Override
  protected void onPointerDown(EventId eventId, MotionEvent event) {
    if (event.getPointerCount() > 2 || pointerIds[0] == INVALID_POINTER_ID) {
      cancelGesture(event);
      return;
    }
    if (event.getEventTime() - firstDownTime > tapTimeout) {
      // The second finger arrived too late for a two-finger gesture — the family
      // convention, as in MultiFingerSwipe. This is a split-tap stream, not a scrub.
      cancelGesture(event);
      return;
    }
    pointerIds[1] = event.getPointerId(event.getActionIndex());
    tracking = true;
    currentSegment = SEGMENT_RIGHT_FIRST;
    segmentConfirmed = false;
    trackingStartTime = event.getEventTime();
    setSegmentStart(event);
    if (!tracking) {
      // setSegmentStart found an inconsistent event and cancelled.
      return;
    }
  }

  @Override
  protected void onMove(EventId eventId, MotionEvent event) {
    if (!tracking) {
      // A scrub is one continuous stream from both fingers landing; unlike the rotate
      // matcher, there is nothing to re-anchor to after a clear.
      return;
    }
    if (event.getPointerCount() != 2) {
      cancelGesture(event);
      return;
    }
    int index0 = event.findPointerIndex(pointerIds[0]);
    int index1 = event.findPointerIndex(pointerIds[1]);
    if (index0 < 0 || index1 < 0) {
      cancelGesture(event);
      return;
    }
    float centroidX = (event.getX(index0) + event.getX(index1)) / 2;
    float centroidY = (event.getY(index0) + event.getY(index1)) / 2;
    // Sample gate: ignore jitter until the centroid has actually travelled.
    if (Math.hypot(centroidX - lastSampleCentroid.x, centroidY - lastSampleCentroid.y)
        < minPixelsBetweenSamples) {
      return;
    }
    currentPositions[0].set(event.getX(index0), event.getY(index0));
    currentPositions[1].set(event.getX(index1), event.getY(index1));
    lastSampleCentroid.set(centroidX, centroidY);
    if (event.getEventTime() - trackingStartTime > TOTAL_TIMEOUT_MS) {
      gestureMotionEventLog(VERBOSE, "Scrub took too long.");
      cancelGesture(event);
      return;
    }
    // HAROLD (D-32): no startGesture() here. Claiming the stream at touch slop — before
    // the first Z leg is confirmed — latched the monitor's gestureStarted flag and
    // suppressed delegation of every plain two-finger swipe (fatally, the lock-screen
    // unlock swipe). The matcher stays in STATE_CLEAR until evaluateSegment confirms
    // the first leg.
    evaluateSegment(eventId, event, centroidX, centroidY);
  }

  @Override
  protected void onPointerUp(EventId eventId, MotionEvent event) {
    if (tracking || pointerIds[0] != INVALID_POINTER_ID) {
      // The Z needs both fingers down throughout; a lift ends it. Pass through.
      cancelGesture(event);
    }
  }

  @Override
  protected void onUp(EventId eventId, MotionEvent event) {
    if (tracking) {
      cancelGesture(event);
    }
    // Not tracking: leave the matcher clear for the next stream (the MultiFingerSwipe
    // convention — cancelling on every up event would delay re-detection).
  }

  /**
   * Classifies the current leg from the centroid's net displacement since the leg
   * started, and advances, completes, or cancels accordingly.
   */
  private void evaluateSegment(
      EventId eventId, MotionEvent event, float centroidX, float centroidY) {
    float dx = centroidX - segmentStartCentroid.x;
    float dy = centroidY - segmentStartCentroid.y;
    double length = Math.hypot(dx, dy);
    if (length < minSegmentLengthPx) {
      // The leg has not formed yet.
      return;
    }
    int direction = classifyDirection(dx, dy);
    int expected = expectedDirection(currentSegment);
    if (direction == expected) {
      if (!pointersAgree(expected)) {
        // One pointer is not travelling with the other. Wait — bounded by the leg
        // length cap and the total timeout, which cancel if it never agrees.
        if (length >= maxSegmentLengthPx) {
          cancelGesture(event);
        }
        return;
      }
      if (currentSegment == SEGMENT_RIGHT_SECOND) {
        // The Z is complete; fire once, fingers still down.
        completeGesture(eventId, event);
        return;
      }
      if (length >= maxSegmentLengthPx) {
        // A leg this long without a turn is a plain swipe, not a Z leg.
        gestureMotionEventLog(VERBOSE, "Scrub leg ran too long without turning.");
        cancelGesture(event);
        return;
      }
      if (!gestureStarted) {
        // HAROLD (D-32): the first leg is confirmed (a later leg's confirmation can
        // only be reached through this one) — only now may the matcher claim the
        // stream. Before this point the matcher stays in STATE_CLEAR, so a plain
        // two-finger swipe is never latched and delegates whole.
        gestureStarted = true;
        startGesture(event);
      }
      segmentConfirmed = true;
      return;
    }
    if (segmentConfirmed
        && currentSegment < SEGMENT_RIGHT_SECOND
        && direction == expectedDirection(currentSegment + 1)) {
      // The turn into the next leg. Re-anchor at the turn point and let the next
      // sample classify the new leg.
      currentSegment++;
      segmentConfirmed = false;
      setSegmentStart(event);
      return;
    }
    if (currentSegment == SEGMENT_DOWN_LEFT
        && (direction == DIRECTION_LEFT || direction == DIRECTION_DOWN)) {
      // The diagonal leg may run wide on one axis; keep waiting, bounded by the cap.
      if (length >= maxSegmentLengthPx) {
        cancelGesture(event);
      }
      return;
    }
    // Any other deviation: not a scrub. Pass the stream through.
    gestureMotionEventLog(
        VERBOSE, "Scrub deviation on leg %d: direction %d.", currentSegment, direction);
    cancelGesture(event);
  }

  /** Whether both pointers are individually travelling in the expected direction. */
  private boolean pointersAgree(int expectedDirection) {
    for (int i = 0; i < 2; i++) {
      float dx = currentPositions[i].x - segmentStartPositions[i].x;
      float dy = currentPositions[i].y - segmentStartPositions[i].y;
      boolean agrees =
          switch (expectedDirection) {
            case DIRECTION_RIGHT -> dx > 0;
            // Projection on the (-1, +1) diagonal: -dx + dy > 0.
            case DIRECTION_DOWN_LEFT -> dy > dx;
            default -> false;
          };
      if (!agrees) {
        return false;
      }
    }
    return true;
  }

  private static int expectedDirection(int segment) {
    return switch (segment) {
      case SEGMENT_RIGHT_FIRST, SEGMENT_RIGHT_SECOND -> DIRECTION_RIGHT;
      case SEGMENT_DOWN_LEFT -> DIRECTION_DOWN_LEFT;
      default -> DIRECTION_NONE;
    };
  }

  private static int classifyDirection(float dx, float dy) {
    float absDx = Math.abs(dx);
    float absDy = Math.abs(dy);
    if (absDx >= 2 * absDy) {
      return dx > 0 ? DIRECTION_RIGHT : DIRECTION_LEFT;
    }
    if (absDy >= 2 * absDx) {
      return dy > 0 ? DIRECTION_DOWN : DIRECTION_UP;
    }
    // Diagonal band: neither axis dominates by two to one.
    if (dx < 0) {
      return dy > 0 ? DIRECTION_DOWN_LEFT : DIRECTION_UP_LEFT;
    }
    return dy > 0 ? DIRECTION_DOWN_RIGHT : DIRECTION_UP_RIGHT;
  }

  /** Anchors the current leg at the pointers' present positions. */
  private void setSegmentStart(MotionEvent event) {
    int index0 = event.findPointerIndex(pointerIds[0]);
    int index1 = event.findPointerIndex(pointerIds[1]);
    if (index0 < 0 || index1 < 0) {
      cancelGesture(event);
      tracking = false;
      return;
    }
    segmentStartPositions[0].set(event.getX(index0), event.getY(index0));
    segmentStartPositions[1].set(event.getX(index1), event.getY(index1));
    currentPositions[0].set(event.getX(index0), event.getY(index0));
    currentPositions[1].set(event.getX(index1), event.getY(index1));
    segmentStartCentroid.set(
        (event.getX(index0) + event.getX(index1)) / 2,
        (event.getY(index0) + event.getY(index1)) / 2);
    lastSampleCentroid.set(segmentStartCentroid.x, segmentStartCentroid.y);
  }

  @Override
  protected String getGestureName() {
    return "Two-Finger Scrub";
  }

  @Override
  public String toString() {
    StringBuilder builder = new StringBuilder(super.toString());
    if (getState() != STATE_GESTURE_CANCELED) {
      builder.append(", Segment: ").append(currentSegment);
    }
    return builder.toString();
  }
}
