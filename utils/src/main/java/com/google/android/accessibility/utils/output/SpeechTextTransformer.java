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

package com.google.android.accessibility.utils.output;

import org.checkerframework.checker.nullness.qual.Nullable;

/**
 * Transforms speech text immediately before it is handed to the text-to-speech pipeline.
 *
 * <p>{@link SpeechControllerImpl} applies the installed transformer to every utterance at the
 * single point where all speech passes on its way to synthesis, after the text has been fully
 * composed. The transformation is speech-only: it must never alter displayed text, node text,
 * or accessibility events. Implementations must be cheap and thread-safe; the transformer is
 * invoked on the speech path for every utterance.
 *
 * <p>Harold installs its pronunciation dictionary as the transformer (layer 3).
 */
public interface SpeechTextTransformer {

  /**
   * Returns the text to speak in place of {@code text}.
   *
   * @param text the fully composed utterance text; never null or empty when called by {@link
   *     SpeechControllerImpl}
   * @return the transformed text, or {@code text} itself when nothing changes; may return null
   *     to decline, in which case the original text is spoken
   */
  @Nullable CharSequence transform(CharSequence text);
}
