package io.github.imtlll.leakcanary.repository

import com.intellij.openapi.application.PathManager
import com.intellij.openapi.project.Project
import io.github.imtlll.leakcanary.model.ArtifactKind
import io.github.imtlll.leakcanary.model.LeakArtifact
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Instant

class ArtifactRepository(project: Project) {
  private val root: Path = Paths.get(
    PathManager.getSystemPath(),
    "leakcanary-assistant",
    project.locationHash,
  )

  fun storeTextArtifact(
    serial: String,
    applicationId: String,
    fileName: String,
    content: String,
    kind: ArtifactKind,
    remotePath: String? = null,
  ): LeakArtifact {
    val path = artifactPath(serial, applicationId, fileName)
    Files.createDirectories(path.parent)
    Files.writeString(path, content)
    return LeakArtifact("cache", remotePath, path, kind, Instant.now())
  }

  fun artifactPath(serial: String, applicationId: String, fileName: String): Path {
    val safeFileName = fileName.replace(Regex("""[^\w.\-]"""), "_")
    return root.resolve(serial).resolve(applicationId).resolve(safeFileName)
  }
}
