package io.github.imtlll.leakcanary.model

import java.nio.file.Path
import java.time.Instant

data class DeviceTarget(
  val serial: String,
  val model: String = "",
  val deviceState: String = "",
  val apiLevel: String? = null,
)

data class AppTarget(
  val applicationId: String,
  val moduleName: String? = null,
  val variantName: String? = null,
)

enum class ArtifactKind {
  LOGCAT,
  TEXT,
  HPROF,
  UNKNOWN,
}

data class LeakArtifact(
  val source: String,
  val remotePath: String?,
  val localPath: Path,
  val kind: ArtifactKind,
  val capturedAt: Instant,
)

data class SourceHint(
  val fqcn: String,
  val memberName: String? = null,
  val confidence: Int = 50,
)

data class LeakTraceNode(
  val className: String,
  val fieldName: String? = null,
  val labels: List<String> = emptyList(),
  val suspectLevel: Int = 0,
)

data class LeakRecord(
  val id: String,
  val title: String,
  val summary: String,
  val rawText: String,
  val sourceHints: List<SourceHint>,
  val trace: List<LeakTraceNode>,
  val signature: String,
  val retainedHeap: String? = null,
  val artifact: LeakArtifact? = null,
  val detectedAt: Instant = Instant.now(),
)

data class LeakSession(
  val id: String,
  val device: DeviceTarget,
  val app: AppTarget,
  val records: List<LeakRecord>,
  val artifacts: List<LeakArtifact>,
  val updatedAt: Instant,
)

data class LeakSnapshot(
  val sessions: List<LeakSession> = emptyList(),
  val apps: List<AppTarget> = emptyList(),
  val devices: List<DeviceTarget> = emptyList(),
  val lastRefresh: Instant? = null,
  val isRefreshing: Boolean = false,
  val status: String = "Idle",
  val error: String? = null,
)
