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

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.annotation.StringRes;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.utils.SharedPreferencesUtils;
import java.util.Locale;

/**
 * HAROLD: fingerprint sensor location guidance (James, 2026-12-02).
 *
 * <p>TalkBack does not describe where an in-screen fingerprint sensor is. Harold speaks the
 * location, anchored to the charging port — a landmark a blind user can find by touch. The
 * descriptions are James's, per device family.
 *
 * <p>Feasibility note: Android exposes no public API for a fingerprint sensor's position or
 * type (in-screen vs side button). This guide is therefore deliberately conservative and
 * table-driven: it only speaks on device families whose in-screen sensor placement is known
 * (Pixel 6 and later, Galaxy S series). Everything else — including side-button sensors,
 * which the user can feel on the side key and which James ruled need no spoken location —
 * gets no guidance. The table lives here so per-device adjustments land in one file.
 */
public final class FingerprintSensorGuide {

  private FingerprintSensorGuide() {}

  /** Whether the user has the guidance switched on (Harold setting; default on, per James). */
  public static boolean isEnabled(Context context) {
    SharedPreferences prefs = SharedPreferencesUtils.getSharedPreferences(context);
    return SharedPreferencesUtils.getBooleanPref(
        prefs,
        context.getResources(),
        R.string.pref_harold_fingerprint_guidance_key,
        /* defaultValue= */ true);
  }

  /**
   * The string resource describing this device's in-screen sensor location, or 0 when this
   * device is not a known in-screen-sensor family (or has no fingerprint sensor at all).
   */
  public static @StringRes int descriptionResId(Context context) {
    if (!context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)) {
      return 0;
    }
    String manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(Locale.US);
    String model = Build.MODEL == null ? "" : Build.MODEL;
    if (manufacturer.contains("google")) {
      // Pixel 6 and later have the in-screen sensor; Pixel 5 and earlier use a rear sensor
      // the user can feel, so they get no spoken location.
      int pixelNumber = parsePixelNumber(model);
      return (pixelNumber >= 6) ? R.string.harold_fingerprint_location_pixel : 0;
    }
    if (manufacturer.contains("samsung")) {
      // Galaxy S series (S10 and later) have the in-screen sensor. Galaxy Z Fold / Z Flip and
      // most A-series models use a side-button sensor the user can feel — excluded on purpose.
      String modelUpper = model.toUpperCase(Locale.US);
      boolean galaxyS =
          modelUpper.startsWith("SM-S9") // S21 and later
              || modelUpper.startsWith("SM-G99") // S20
              || modelUpper.startsWith("SM-G98") // S20
              || modelUpper.startsWith("SM-G97"); // S10
      return galaxyS ? R.string.harold_fingerprint_location_galaxy : 0;
    }
    return 0;
  }

  /** Parses "Pixel 8 Pro" -> 8; returns -1 when the model is not a numbered Pixel. */
  private static int parsePixelNumber(String model) {
    try {
      String trimmed = model.trim();
      if (!trimmed.startsWith("Pixel ")) {
        return -1;
      }
      String rest = trimmed.substring("Pixel ".length()).trim();
      int end = 0;
      while (end < rest.length() && Character.isDigit(rest.charAt(end))) {
        end++;
      }
      return (end == 0) ? -1 : Integer.parseInt(rest.substring(0, end));
    } catch (Exception e) {
      return -1;
    }
  }
}
