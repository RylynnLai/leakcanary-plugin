package io.github.imtlll.leakcanary.startup

import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.StartupActivity
import io.github.imtlll.leakcanary.service.LeakReportService

class LeakCanaryStartupActivity : StartupActivity.DumbAware {
  override fun runActivity(project: Project) {
    project.service<LeakReportService>().refreshInBackground("startup")
  }
}
