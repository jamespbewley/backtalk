/*
 * Copyright 2026 Backtalk contributors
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

package com.google.android.accessibility.talkback.directtouch

import android.view.accessibility.AccessibilityNodeInfo

/**
 * HAROLD Stage G (D-45): the node-poor test. An app whose foreground window
 * exposes at most [NODE_POOR_THRESHOLD] accessibility nodes gives a screen
 * reader almost nothing to work with — the game/canvas case Direct Touch
 * exists for — so Harold surfaces the Direct Touch prompt for it.
 *
 * The threshold and the counting shape are Batch O's Q6 rule (spec section
 * 9): breadth/depth counting that stops as soon as the count passes the
 * threshold, so a large tree costs a bounded amount. Fail-open here means
 * fail CLOSED for prompting: a null root or any failure reads as NOT
 * node-poor, so Harold never prompts — and never risks closing an app on a
 * No — on a guess. (Batch O's rotor surfacing treats a missing focus node
 * as node-poor; surfacing a rotor step is harmless, prompting is not, so
 * the two call sites deliberately differ on the null case.)
 */
object DirectTouchNodeProbe {
  const val NODE_POOR_THRESHOLD = 10

  fun isNodePoor(root: AccessibilityNodeInfo?): Boolean {
    if (root == null) {
      return false
    }
    return try {
      var count = 0
      val stack = ArrayDeque<AccessibilityNodeInfo>()
      stack.addLast(root)
      while (stack.isNotEmpty()) {
        val current = stack.removeLast()
        count++
        if (count > NODE_POOR_THRESHOLD) {
          return false
        }
        for (i in 0 until current.childCount) {
          current.getChild(i)?.let { stack.addLast(it) }
        }
      }
      true
    } catch (e: Exception) {
      false
    }
  }
}
