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

import com.google.android.accessibility.utils.output.SpeechTextTransformer;
import java.util.Arrays;
import java.util.List;
import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * HAROLD (D-34): chains several {@link SpeechTextTransformer}s into the single transformer
 * the speech controller accepts, applying them in order — each stage receives the previous
 * stage's output. A stage that returns null declines, leaving the text as the previous
 * stage left it; a stage that throws is skipped, so one broken stage can neither break the
 * stages after it nor stall speech (fail-open per stage, on top of the speech controller's
 * own fail-open wrapper).
 *
 * <p>Harold installs the pronunciation dictionary first and the whole-utterance stages
 * after it (the shade-title substitution, then the launcher-page substitution, then
 * the battery substitution): the dictionary is word-level and may rewrite anywhere in
 * an utterance, while the later stages fire only when the whole utterance matches
 * their stock shape, so they must judge the final text — and each such stage's pattern
 * is written so it cannot match an earlier stage's output.
 *
 * <p>STAGED (Stage E): only the dictionary stage is wired at this point — {@code
 * TalkBackService} constructs the composite with the dictionary alone. The shade,
 * launcher, and battery stages slot into this same composite, in the order above, as
 * their stages land; no other code changes are needed when they do.
 */
public final class CompositeSpeechTextTransformer implements SpeechTextTransformer {

  private final List<SpeechTextTransformer> stages;

  public CompositeSpeechTextTransformer(SpeechTextTransformer... stages) {
    this.stages = Arrays.asList(stages);
  }

  @Override
  public @Nullable CharSequence transform(CharSequence text) {
    CharSequence result = text;
    for (SpeechTextTransformer stage : stages) {
      try {
        CharSequence next = stage.transform(result);
        if (next != null) {
          result = next;
        }
      } catch (RuntimeException e) {
        // Fail open: keep the text as the previous stage left it and continue the chain.
      }
    }
    return result;
  }
}
