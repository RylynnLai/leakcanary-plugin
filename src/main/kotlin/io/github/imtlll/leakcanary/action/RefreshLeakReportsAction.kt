package io.github.imtlll.leakcanary.action

import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.components.service
import io.github.imtlll.leakcanary.service.LeakReportService

class RefreshLeakReportsAction : AnAction() {
  override fun actionPerformed(e: AnActionEvent) {
    e.project?.service<LeakReportService>()?.refreshInBackground("manual")
  }

  override fun update(e: AnActionEvent) {
    e.presentation.isEnabled = e.project != null
  }

  override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT
}
