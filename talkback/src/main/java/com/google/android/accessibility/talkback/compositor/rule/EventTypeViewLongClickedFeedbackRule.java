/*
 * Copyright (C) 2023 Google Inc.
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

import static com.google.android.accessibility.talkback.compositor.Compositor.EVENT_TYPE_VIEW_LONG_CLICKED;

import android.content.Context;
import com.google.android.accessibility.talkback.R;
import com.google.android.accessibility.talkback.compositor.Compositor.HandleEventOptions;
import com.google.android.accessibility.talkback.compositor.EventFeedback;
import com.google.android.accessibility.talkback.compositor.TalkBackFeedbackProvider;
import com.google.android.accessibility.talkback.gesture.HaroldSoundSets;
import com.google.android.accessibility.talkback.gesture.HaroldSoundSets.SoundEvent;
import java.util.Map;
import java.util.function.Function;

/**
 * Event feedback rules for {@link EVENT_TYPE_VIEW_LONG_CLICKED} event. These rules will provide the
 * event feedback output function by inputting the {@link HandleEventOptions} and outputting {@link
 * EventFeedback}.
 */
public class EventTypeViewLongClickedFeedbackRule {

  /**
   * Adds the feedback rules to the provided event feedback rules map. So {@link
   * TalkBackFeedbackProvider} can provide the event feedback by the rules.
   *
   * @param eventFeedbackRules the event feedback rules
   * @param context the context for resolving the active style's sound set (HAROLD VO-3)
   */
  public static void addFeedbackRule(
      Map<Integer, Function<HandleEventOptions, EventFeedback>> eventFeedbackRules,
      Context context) {
    eventFeedbackRules.put(
        EVENT_TYPE_VIEW_LONG_CLICKED,
        (eventOptions) ->
            EventFeedback.builder()
                // HAROLD (Decisions 20/24, VO-3): the long-press sound is the active
                // style's LONG_PRESS sound — under VoiceOver Familiar, the activate
                // asset (VoiceOver has no separate long-press earcon).
                .setEarcon(
                    HaroldSoundSets.soundFor(context, SoundEvent.LONG_PRESS, R.raw.long_clicked))
                .setHaptic(R.array.view_long_clicked_pattern)
                .build());
  }
}
