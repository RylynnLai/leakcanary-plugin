package io.github.imtlll.leakcanary.adb

import io.github.imtlll.leakcanary.model.ArtifactKind
import io.github.imtlll.leakcanary.model.DeviceTarget
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.isExecutable

class AdbClient {
  data class RemoteArtifact(val path: String, val kind: ArtifactKind)

  fun resolveAdbPath(): Path? {
    val candidates = buildList {
      System.getenv("ANDROID_SDK_ROOT")?.let { add(Paths.get(it, "platform-tools", "adb")) }
      System.getenv("ANDROID_HOME")?.let { add(Paths.get(it, "platform-tools", "adb")) }
      add(Paths.get(System.getProperty("user.home"), "Library", "Android", "sdk", "platform-tools", "adb"))
      System.getenv("PATH")
        ?.split(File.pathSeparator)
        ?.map { Paths.get(it, "adb") }
        ?.let { addAll(it) }
    }

    return candidates.firstOrNull { it.exists() && it.isExecutable() }
  }

  fun listDevices(): List<DeviceTarget> {
    val adb = resolveAdbPath() ?: return emptyList()
    val result = runTextCommand(listOf(adb.toString(), "devices", "-l"), Duration.ofSeconds(10))
    if (result.exitCode != 0) return emptyList()

    return result.stdout
      .lineSequence()
      .drop(1)
      .map(String::trim)
      .filter { it.isNotEmpty() && !it.startsWith("*") }
      .mapNotNull { line ->
        val parts = line.split(Regex("\\s+"))
        if (parts.size < 2) return@mapNotNull null
        val serial = parts[0]
        val state = parts[1]
        val model = parts.firstOrNull { it.startsWith("model:") }?.substringAfter("model:") ?: ""
        val api = parts.firstOrNull { it.startsWith("sdk:") }?.substringAfter("sdk:")
        DeviceTarget(serial = serial, model = model.replace('_', ' '), deviceState = state, apiLevel = api)
      }
      .filter { it.deviceState == "device" }
      .toList()
  }

  fun dumpLeakCanaryLogcat(serial: String): String {
    val adb = resolveAdbPath() ?: return ""
    val result = runTextCommand(
      listOf(adb.toString(), "-s", serial, "logcat", "-d", "-v", "threadtime", "LeakCanary:V", "*:S"),
      Duration.ofSeconds(15),
    )
    return result.stdout
  }

  fun findArtifacts(serial: String, applicationId: String): List<RemoteArtifact> {
    val adb = resolveAdbPath() ?: return emptyList()
    val script = """
      for d in files/leakcanary cache/leakcanary no_backup/leakcanary; do
        if [ -d "${'$'}d" ]; then
          find "${'$'}d" -maxdepth 3 -type f
        fi
      done
    """.trimIndent()
    val result = runTextCommand(
      listOf(adb.toString(), "-s", serial, "shell", "run-as", applicationId, "sh", "-c", script),
      Duration.ofSeconds(15),
    )
    if (result.exitCode != 0) return emptyList()

    return result.stdout.lineSequence()
      .map(String::trim)
      .filter { it.isNotEmpty() }
      .distinct()
      .map { RemoteArtifact(it, inferKind(it)) }
      .toList()
  }

  fun pullArtifact(serial: String, applicationId: String, remotePath: String, destination: Path): Boolean {
    val adb = resolveAdbPath() ?: return false
    Files.createDirectories(destination.parent)
    val result = runBinaryCommand(
      listOf(adb.toString(), "-s", serial, "exec-out", "run-as", applicationId, "cat", remotePath),
      Duration.ofSeconds(20),
    )
    if (result.exitCode != 0 || result.stdout.isEmpty()) return false
    Files.write(destination, result.stdout)
    return true
  }

  private fun inferKind(path: String): ArtifactKind {
    val lower = path.lowercase()
    return when {
      lower.endsWith(".hprof") -> ArtifactKind.HPROF
      lower.endsWith(".txt") || lower.endsWith(".log") || lower.endsWith(".json") -> ArtifactKind.TEXT
      else -> ArtifactKind.UNKNOWN
    }
  }

  private fun runTextCommand(command: List<String>, timeout: Duration): CommandResult {
    val binary = runBinaryCommand(command, timeout)
    return CommandResult(binary.exitCode, binary.stdout.toString(StandardCharsets.UTF_8), binary.stderr)
  }

  private fun runBinaryCommand(command: List<String>, timeout: Duration): BinaryCommandResult {
    val process = ProcessBuilder(command)
      .redirectErrorStream(false)
      .start()

    val stdout = ByteArrayOutputStream()
    val stderr = ByteArrayOutputStream()
    process.inputStream.copyTo(stdout)
    process.errorStream.copyTo(stderr)

    if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
      process.destroyForcibly()
      return BinaryCommandResult(-1, stdout.toByteArray(), "Timed out")
    }

    return BinaryCommandResult(process.exitValue(), stdout.toByteArray(), stderr.toString(StandardCharsets.UTF_8))
  }

  private data class CommandResult(val exitCode: Int, val stdout: String, val stderr: String)
  private data class BinaryCommandResult(val exitCode: Int, val stdout: ByteArray, val stderr: String)
}
