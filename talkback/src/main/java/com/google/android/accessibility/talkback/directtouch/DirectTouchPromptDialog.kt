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

import android.content.Context
import android.content.DialogInterface
import android.view.LayoutInflater
import android.view.View
import com.google.android.accessibility.talkback.R
import com.google.android.accessibility.talkback.dialog.BaseDialog

/**
 * HAROLD Stage G (D-45): the spoken Yes/No prompt shown when a node-poor app
 * that has no per-app Direct Touch assignment comes to the front. The dialog
 * message is James's verbatim wording (R.string.direct_touch_prompt_message)
 * and the two buttons are its Yes and No, so what Harold says is exactly:
 * "Direct Touch is needed for this app to work properly with your screen
 * reader. Would you like to turn it on now? Yes/No."
 *
 * The interaction shape follows the base's dialog machinery the way the old
 * repo's DirectTouchDialog did (a BaseDialog shown from the service, clicks
 * routed back through a callback), with one deliberate difference: this is
 * NOT a FirstTimeUseDialog. That class carries a "don't show again"
 * checkbox and a persisted show-preference; James's No policy requires the
 * prompt to be asked again on the next open after a No, so there is no
 * checkbox and nothing is persisted about having asked.
 *
 * Yes turns Direct Touch on for the app, persistently. No leaves the
 * assignment unset; the controller then sends the user Home (see
 * DirectTouchController.onDirectTouchPromptAnswer for why Home is the
 * honest form of "the app closes" available to an accessibility service).
 */
class DirectTouchPromptDialog(
  context: Context,
  private val onAnswer: (packageName: String, yes: Boolean) -> Unit,
) : BaseDialog(context, R.string.direct_touch_prompt_title, /* pipeline= */ null) {

  private var packageName: String? = null

  init {
    setPositiveButtonStringRes(android.R.string.yes)
    setNegativeButtonStringRes(android.R.string.no)
  }

  fun showForPackage(pkg: String) {
    packageName = pkg
    showDialog()
  }

  fun isShowingFor(pkg: String): Boolean = packageName == pkg

  override fun handleDialogClick(buttonClicked: Int) {
    val pkg = packageName ?: return
    when (buttonClicked) {
      DialogInterface.BUTTON_POSITIVE -> onAnswer(pkg, /* yes= */ true)
      DialogInterface.BUTTON_NEGATIVE -> onAnswer(pkg, /* yes= */ false)
    }
  }

  override fun handleDialogDismiss() {
    packageName = null
  }

  override fun getMessageString(): String =
    context.getString(R.string.direct_touch_prompt_message)

  override fun getCustomizedView(inflater: LayoutInflater): View? = null
}
