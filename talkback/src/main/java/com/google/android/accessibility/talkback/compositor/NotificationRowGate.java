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

package com.google.android.accessibility.talkback.compositor;

import android.text.TextUtils;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;
import com.google.android.accessibility.talkback.imagecaption.ImageContents;
import com.google.android.accessibility.utils.Role;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * HAROLD (D-35): identifies notification rows in the SystemUI shade, and unlabelled
 * decorative icons inside them, so the description layer can keep label words out of
 * notification readings. James's rule (D-27, restated for D-35): a notification reading is
 * the app name and the notification content — not the row's role marker ("notification")
 * and not the generated type word ("image") of the header's unlabelled icon.
 *
 * <p>The gate is structural, never textual: it empties role slots for gated nodes and
 * never compares spoken text against the struck words, so genuine content containing
 * those words (in text or content-description slots, which this gate never opens) reads
 * in full, and any locale's role marker dies with the slot. Every check fails open — a
 * missed identification leaves today's behavior exactly as it was.
 *
 * <p>The view-id strings are AOSP SystemUI knowledge, labeled as such: SystemUI is not in
 * this repo, so neither id is provable from Harold's code. The row id is the one named in
 * the D-35 audit; the stack-scroller id is AOSP's {@code NotificationStackScrollLayout}
 * id, included as the audit's second test. One UI equivalents are unconfirmed — the
 * three-test gate (id / stack parent / ancestor) plus fail-open is the mitigation.
 *
 * <p>D-37 reuses this gate for action labels: {@link #isNotificationRowAnywhere} decides
 * whether a node's dismiss action is labelled "Clear" (notifications) instead of
 * "Dismiss" (everything else). Per James's ruling (2026-12-04), "Clear" applies wherever
 * notifications pop up — the Notification Center, heads-up banners, and the lock screen —
 * so that test deliberately does NOT require shade-stack ancestry: a row is a row on any
 * of those surfaces, and the row view-id leg above is what identifies it there.
 */
public final class NotificationRowGate {

  private static final String SYSTEM_UI_PACKAGE_NAME = "com.android.systemui";

  // AOSP SystemUI's ExpandableNotificationRow view id (external knowledge, see above).
  private static final String NOTIFICATION_ROW_VIEW_ID =
      "com.android.systemui:id/expandableNotificationRow";

  // AOSP SystemUI's NotificationStackScrollLayout view id (external knowledge, see above).
  private static final String NOTIFICATION_STACK_SCROLLER_VIEW_ID =
      "com.android.systemui:id/notification_stack_scroller";

  // Bound on the ancestor walk used for descendants of a row; notification header icons
  // sit a few levels below their row, and the bound keeps a pathological tree cheap.
  private static final int MAX_ANCESTOR_WALK = 16;

  private NotificationRowGate() {}

  /**
   * Whether {@code node} is a notification row in the SystemUI shade: its package is
   * SystemUI AND (its view id is the notification row id OR it is a direct child of the
   * notification stack scroller).
   */
  public static boolean isNotificationRow(@Nullable AccessibilityNodeInfoCompat node) {
    try {
      if (node == null || !isSystemUiNode(node)) {
        return false;
      }
      if (NOTIFICATION_ROW_VIEW_ID.equals(node.getViewIdResourceName())) {
        return true;
      }
      AccessibilityNodeInfoCompat parent = node.getParent();
      return parent != null
          && NOTIFICATION_STACK_SCROLLER_VIEW_ID.equals(parent.getViewIdResourceName());
    } catch (RuntimeException e) {
      // Fail open: an unidentifiable node is not a row, and nothing changes for it.
      return false;
    }
  }

  /** Whether {@code node} is a notification row or has one as a bounded ancestor. */
  public static boolean isWithinNotificationRow(@Nullable AccessibilityNodeInfoCompat node) {
    try {
      AccessibilityNodeInfoCompat current = node;
      for (int depth = 0; current != null && depth <= MAX_ANCESTOR_WALK; depth++) {
        if (isNotificationRow(current)) {
          return true;
        }
        current = current.getParent();
      }
      return false;
    } catch (RuntimeException e) {
      return false;
    }
  }

  /**
   * HAROLD (D-37): whether {@code node} is a notification row — or sits inside one, as
   * group child rows sit inside their summary row — on ANY surface where notifications
   * pop up: the Notification Center, heads-up banners, and the lock screen. This is the
   * gate for the "Clear" action label (see {@code CustomActionMenu}): James's ruling
   * (2026-12-04) is that clearing a notification is called "Clear" everywhere
   * notifications appear, so unlike a shade-only test this one deliberately does NOT
   * require stack-scroller ancestry — heads-up rows wear the same row class outside the
   * shade and are caught by the row view-id leg of {@link #isNotificationRow}, and
   * lock-screen rows ride the same stack as the shade. The identification is the D-35
   * gate's: SystemUI package plus row view-id, stack-parent, or ancestor evidence —
   * structural, never textual — and it fails open: an unidentified node is not a row,
   * and its dismiss action keeps the general "Dismiss" label.
   */
  public static boolean isNotificationRowAnywhere(
      @Nullable AccessibilityNodeInfoCompat node) {
    return isWithinNotificationRow(node);
  }

  /**
   * Whether {@code node} is an unlabelled image inside a notification row: an image-role
   * SystemUI node carrying no text, no content description, and no label of any kind
   * (framework labelledBy or Harold label), with a notification row among its ancestors.
   * A labelled image is not matched — it keeps its label in full; only the generated type
   * word for label-less decorative icons is in scope.
   */
  public static boolean isUnlabelledImageWithinNotificationRow(
      @Nullable AccessibilityNodeInfoCompat node, @Nullable ImageContents imageContents) {
    try {
      if (node == null
          || Role.getRole(node) != Role.ROLE_IMAGE
          || !isSystemUiNode(node)
          || !TextUtils.isEmpty(node.getText())
          || !TextUtils.isEmpty(node.getContentDescription())
          || node.getLabeledBy() != null
          || !TextUtils.isEmpty(
              AccessibilityNodeFeedbackUtils.getNodeLabelText(node, imageContents))) {
        return false;
      }
      return isWithinNotificationRow(node);
    } catch (RuntimeException e) {
      return false;
    }
  }

  private static boolean isSystemUiNode(AccessibilityNodeInfoCompat node) {
    CharSequence packageName = node.getPackageName();
    return packageName != null && SYSTEM_UI_PACKAGE_NAME.contentEquals(packageName);
  }
}
