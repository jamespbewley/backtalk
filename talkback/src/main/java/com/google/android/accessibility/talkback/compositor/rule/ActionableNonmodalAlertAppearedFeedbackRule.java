/*
 * Copyright (C) 2024 Google Inc.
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
package com.google.android.accessibility.talkback.compositor.rule;

import static com.google.android.accessibility.talkback.compositor.Compositor.EVENT_ACTIONABLE_NONMODAL_ALERT_APPEARED;

import android.content.Context;
import com.google.android.accessibility.talkback.compositor.Compositor.HandleEventOptions;
import com.google.android.accessibility.talkback.compositor.EventFeedback;
import com.google.android.accessibility.talkback.compositor.GlobalVariables;
import java.util.Map;
import java.util.function.Function;

/**
 * Event feedback rules for {@link EVENT_ACTIONABLE_NONMODAL_ALERT_APPEARED} event. These rules will
 * provide the event feedback output function by inputting the {@link HandleEventOptions} and
 * outputting {@link EventFeedback}.
 *
 * <p>HAROLD (D-39): the announcement this rule used to produce is retired. Its only content was
 * the gesture-instruction tail ("Swipe down with four fingers to access."), which James ruled
 * out, and unlike the heads-up and suggestions announcements it has no availability line to keep.
 * The pane's own window feedback carries its title, so this rule now produces no speech in all
 * cases (usage hints on or off). The rule stays registered so the event's handling is explicit
 * rather than absent.
 */
public final class ActionableNonmodalAlertAppearedFeedbackRule {

  private ActionableNonmodalAlertAppearedFeedbackRule() {}

  /**
   * Adds the feedback rules to the provided event feedback rules map. So {@link
   * TalkBackFeedbackProvider} can provide the event feedback by the rules.
   *
   * @param eventFeedbackRules the event feedback rules
   * @param context the parent context
   * @param globalVariables the global compositor variables
   */
  public static void addFeedbackRule(
      Map<Integer, Function<HandleEventOptions, EventFeedback>> eventFeedbackRules,
      Context context,
      GlobalVariables globalVariables) {
    eventFeedbackRules.put(
        EVENT_ACTIONABLE_NONMODAL_ALERT_APPEARED,
        eventOptions -> EventFeedback.builder().build());
  }
}
