package io.github.imtlll.leakcanary.navigation

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.psi.JavaPsiFacade
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import io.github.imtlll.leakcanary.model.LeakArtifact
import io.github.imtlll.leakcanary.model.LeakRecord

class SourceNavigator(private val project: Project) {

  fun openSource(record: LeakRecord): Boolean {
    val scope = GlobalSearchScope.projectScope(project)
    return record.sourceHints.any { hint ->
      ReadAction.compute<Boolean, Throwable> {
        val psiClass = JavaPsiFacade.getInstance(project).findClasses(hint.fqcn, scope).firstOrNull()
        if (psiClass?.containingFile?.virtualFile != null) {
          FileEditorManager.getInstance(project).openFile(psiClass.containingFile.virtualFile, true)
          true
        } else {
          val fileName = "${hint.fqcn.substringAfterLast('.')}.kt"
          val fallback = FilenameIndex.getVirtualFilesByName(project, fileName, scope).firstOrNull()
            ?: FilenameIndex.getVirtualFilesByName(project, fileName.removeSuffix(".kt") + ".java", scope).firstOrNull()
          if (fallback != null) {
            FileEditorManager.getInstance(project).openFile(fallback, true)
            true
          } else {
            false
          }
        }
      }
    }
  }

  fun openArtifact(artifact: LeakArtifact): Boolean {
    val virtualFile = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(artifact.localPath) ?: return false
    FileEditorManager.getInstance(project).openFile(virtualFile, true)
    return true
  }
}
