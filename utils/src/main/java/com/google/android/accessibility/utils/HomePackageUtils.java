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

package com.google.android.accessibility.utils;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * HAROLD (D-20 / D-36): the one shared resolver for the device's HOME (launcher) package.
 *
 * <p>The resolution — an {@code ACTION_MAIN} / {@code CATEGORY_HOME} intent resolved
 * through the package manager — was originally a private method of {@code
 * WindowEventInterpreter} (D-20, window titles). D-36 needs the same answer at the pager
 * composition seam, and the audit for that item calls for one shared helper rather than a
 * second, divergent copy of the logic, so the resolver lives here and both call sites
 * delegate to it.
 *
 * <p>The result is resolved lazily on first use and cached for the process lifetime,
 * exactly as the interpreter's instance cache behaved (the interpreter lives for the
 * service's lifetime, so the two are equivalent in practice): a mid-session launcher
 * change is picked up on the next service start. Fail-open throughout: any failure
 * resolves to null / false, and callers fall through to their unrenamed behavior.
 */
public final class HomePackageUtils {

  private static @Nullable String homePackageName;
  private static boolean homePackageNameResolved;

  private HomePackageUtils() {}

  /**
   * Returns the device's HOME (launcher) package, resolving it on first use and caching
   * the result. Null when no HOME activity resolves — callers then fail open.
   */
  public static @Nullable String getHomePackageName(PackageManager packageManager) {
    if (!homePackageNameResolved) {
      homePackageNameResolved = true;
      try {
        Intent homeIntent =
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo resolveInfo =
            packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
        if (resolveInfo != null && resolveInfo.activityInfo != null) {
          homePackageName = resolveInfo.activityInfo.packageName;
        }
      } catch (RuntimeException e) {
        // Fail open: no launcher renaming this session.
      }
    }
    return homePackageName;
  }

  /** Whether the given package is the device's HOME (launcher) package. */
  public static boolean isHomePackage(
      PackageManager packageManager, @Nullable CharSequence packageName) {
    if (packageName == null) {
      return false;
    }
    String homePackage = getHomePackageName(packageManager);
    return homePackage != null && homePackage.contentEquals(packageName);
  }
}
