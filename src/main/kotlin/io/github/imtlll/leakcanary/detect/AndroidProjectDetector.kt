package io.github.imtlll.leakcanary.detect

import io.github.imtlll.leakcanary.model.AppTarget
import java.nio.file.Files
import java.nio.file.Path
import java.util.TreeSet
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.name

class AndroidProjectDetector {

  fun detectApps(projectBasePath: Path): List<AppTarget> {
    if (!Files.exists(projectBasePath)) return emptyList()

    val candidates = linkedMapOf<String, AppTarget>()

    Files.walk(projectBasePath, 5).use { paths ->
      paths.filter { it.isRegularFile() }.forEach { file ->
        when {
          file.name == "AndroidManifest.xml" -> {
            extractManifestPackage(file)?.let { appId ->
              candidates.putIfAbsent(appId, AppTarget(appId, moduleName = inferModuleName(projectBasePath, file)))
            }
          }

          file.name == "build.gradle" || file.name == "build.gradle.kts" -> {
            extractGradleApplicationIds(file).forEach { appId ->
              candidates.putIfAbsent(appId, AppTarget(appId, moduleName = inferModuleName(projectBasePath, file)))
            }
          }
        }
      }
    }

    return candidates.values.sortedBy { it.applicationId }
  }

  private fun extractManifestPackage(file: Path): String? {
    val text = runCatching { Files.readString(file) }.getOrNull() ?: return null
    val pkg = PACKAGE_REGEX.find(text)?.groupValues?.get(1)?.trim()
    return pkg?.takeIf { it.count { ch -> ch == '.' } >= 1 }
  }

  private fun extractGradleApplicationIds(file: Path): Set<String> {
    val text = runCatching { Files.readString(file) }.getOrNull() ?: return emptySet()
    val matches = TreeSet<String>()

    APPLICATION_ID_REGEX.findAll(text).forEach { matches += it.groupValues[2].trim() }
    if (matches.isEmpty()) {
      NAMESPACE_REGEX.findAll(text).forEach { matches += it.groupValues[2].trim() }
    }
    return matches
  }

  private fun inferModuleName(projectBasePath: Path, file: Path): String? {
    val relative = runCatching { projectBasePath.relativize(file.parent) }.getOrNull() ?: return null
    return relative.firstOrNull()?.toString()
  }

  private companion object {
    val PACKAGE_REGEX = Regex("""package\s*=\s*"([^"]+)"""")
    val APPLICATION_ID_REGEX = Regex("""\b(applicationId)\s*(?:=)?\s*["']([^"']+)["']""")
    val NAMESPACE_REGEX = Regex("""\b(namespace)\s*(?:=)?\s*["']([^"']+)["']""")
  }
}
