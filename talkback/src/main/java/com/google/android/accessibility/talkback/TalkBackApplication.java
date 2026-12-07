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

package com.google.android.accessibility.talkback;

import android.app.Application;
import com.google.android.accessibility.talkback.migration.SettingsImporter;
import com.google.android.accessibility.talkback.training.PageConfigMapperImpl;
import com.google.android.accessibility.talkback.training.TalkBackDisabledWarmingDialogImpl;
import com.google.android.accessibility.talkback.training.TrainingConfigMapperImpl;
import com.google.android.accessibility.talkback.training.TrainingSectionLoggerImpl;
import com.google.android.accessibility.talkback.training.content.TutorialContentSupplierImpl;
import com.google.android.accessibility.talkback.trainingcommon.TrainingActivityInterfaceInjector;
import com.google.android.accessibility.talkback.trainingcommon.content.TutorialContentInterfaceInjector;
import com.google.android.accessibility.utils.FormFactorUtils;
import com.google.android.libraries.accessibility.utils.log.LogUtils;

/** A top level Application for TalkBack. */
public class TalkBackApplication extends Application {

  private static final String TAG = "TalkBackApplication";

  @Override
  public void onCreate() {
    super.onCreate();

    // Before anything loads the preferences, so settings from the old app ID are not overwritten.
    // Fail-open (B15, Harold 2.2 startup crash): the import runs BEFORE
    // FormFactorUtils.initialize() below, and anything it throws used to kill
    // Application.onCreate() — and with it the whole process — before the form-factor
    // singleton existed, so the service then died in onServiceConnected() with
    // "We need to initialize FormFactorUtils before checking the type of form factor."
    // The import's own try/catch covers only Exception inside importFromOldApp; the
    // prefs load, the user-unlocked check and the final commit sit outside it, and
    // Error subclasses escape it entirely. A failed import must never take the app
    // down: the service still starts, on the current settings, and the import is
    // retried on the next start (a failed attempt does not stamp KEY_DONE).
    try {
      SettingsImporter.importIfNeeded(this);
    } catch (Throwable t) {
      LogUtils.e(TAG, t, "Settings import failed; continuing with current settings.");
    }

    FormFactorUtils.initialize(this);
    PackageNameProvider.initialize(this);
    TrainingActivityInterfaceInjector.initialize(
        new TrainingConfigMapperImpl(),
        new PageConfigMapperImpl(),
        TrainingSectionLoggerImpl::new,
        TalkBackDisabledWarmingDialogImpl::new);
    TutorialContentInterfaceInjector.initialize(new TutorialContentSupplierImpl());
  }
}
