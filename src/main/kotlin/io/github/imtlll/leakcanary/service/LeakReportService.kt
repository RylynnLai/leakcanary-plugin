package io.github.imtlll.leakcanary.service

import com.intellij.notification.NotificationType
import com.intellij.notification.Notifications
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.Service
import com.intellij.openapi.project.Project
import com.intellij.util.concurrency.AppExecutorUtil
import io.github.imtlll.leakcanary.adb.AdbClient
import io.github.imtlll.leakcanary.detect.AndroidProjectDetector
import io.github.imtlll.leakcanary.model.ArtifactKind
import io.github.imtlll.leakcanary.model.LeakArtifact
import io.github.imtlll.leakcanary.model.LeakRecord
import io.github.imtlll.leakcanary.model.LeakSession
import io.github.imtlll.leakcanary.model.LeakSnapshot
import io.github.imtlll.leakcanary.parser.LeakArtifactParser
import io.github.imtlll.leakcanary.repository.ArtifactRepository
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

@Service(Service.Level.PROJECT)
class LeakReportService(private val project: Project) {
  interface Listener {
    fun snapshotUpdated(snapshot: LeakSnapshot)
  }

  private val executor = AppExecutorUtil.createBoundedApplicationPoolExecutor("LeakCanaryAssistant", 1)
  private val detector = AndroidProjectDetector()
  private val adb = AdbClient()
  private val parser = LeakArtifactParser()
  private val repository = ArtifactRepository(project)
  private val listeners = CopyOnWriteArrayList<Listener>()
  private val knownRecordIds = linkedSetOf<String>()
  private val refreshing = AtomicBoolean(false)

  @Volatile
  private var snapshot: LeakSnapshot = LeakSnapshot(status = "Waiting for refresh")

  fun currentSnapshot(): LeakSnapshot = snapshot

  fun addListener(listener: Listener) {
    listeners += listener
  }

  fun removeListener(listener: Listener) {
    listeners -= listener
  }

  fun refreshInBackground(reason: String = "manual") {
    if (!refreshing.compareAndSet(false, true)) return
    publish(snapshot.copy(isRefreshing = true, status = "Refreshing LeakCanary data ($reason)...", error = null))
    executor.submit {
      try {
        refresh(reason)
      } finally {
        refreshing.set(false)
      }
    }
  }

  private fun refresh(reason: String) {
    val adbPath = adb.resolveAdbPath()
    if (adbPath == null) {
      publish(LeakSnapshot(status = "adb not found", error = "Install Android SDK platform-tools or expose adb in PATH"))
      return
    }

    val basePath = project.basePath?.let(java.nio.file.Paths::get)
    if (basePath == null) {
      publish(LeakSnapshot(status = "Project path is unavailable", error = "Cannot inspect the opened project"))
      return
    }

    val devices = adb.listDevices()
    val apps = detector.detectApps(basePath)
    if (apps.isEmpty()) {
      publish(LeakSnapshot(devices = devices, status = "No Android application IDs detected in the project", error = null))
      return
    }

    val sessions = mutableListOf<LeakSession>()
    val newRecords = mutableListOf<LeakRecord>()

    for (device in devices) {
      for (app in apps) {
        val artifacts = mutableListOf<LeakArtifact>()
        val records = linkedMapOf<String, LeakRecord>()

        val logcat = adb.dumpLeakCanaryLogcat(device.serial)
        if (logcat.isNotBlank()) {
          val logArtifact = repository.storeTextArtifact(
            serial = device.serial,
            applicationId = app.applicationId,
            fileName = "logcat-${reason.lowercase()}.log",
            content = logcat,
            kind = ArtifactKind.LOGCAT,
          )
          artifacts += logArtifact
          parser.parseLogcat(logcat).forEach { records.putIfAbsent(it.signature, it.copy(artifact = logArtifact)) }
        }

        adb.findArtifacts(device.serial, app.applicationId).take(12).forEach { remote ->
          val localPath = repository.artifactPath(
            serial = device.serial,
            applicationId = app.applicationId,
            fileName = remote.path.substringAfterLast('/'),
          )
          if (adb.pullArtifact(device.serial, app.applicationId, remote.path, localPath)) {
            val artifact = LeakArtifact(
              source = "device",
              remotePath = remote.path,
              localPath = localPath,
              kind = remote.kind,
              capturedAt = Instant.now(),
            )
            artifacts += artifact
            if (remote.kind == ArtifactKind.TEXT || remote.kind == ArtifactKind.UNKNOWN) {
              runCatching { Files.readString(localPath) }.getOrNull()
                ?.let { parser.parseText(it, artifact) }
                ?.forEach { records.putIfAbsent(it.signature, it) }
            }
          }
        }

        if (records.isNotEmpty() || artifacts.isNotEmpty()) {
          val session = LeakSession(
            id = "${device.serial}:${app.applicationId}",
            device = device,
            app = app,
            records = records.values.toList(),
            artifacts = artifacts.sortedByDescending { it.capturedAt },
            updatedAt = Instant.now(),
          )
          sessions += session
          records.values.filter { knownRecordIds.add(it.id) }.forEach(newRecords::add)
        }
      }
    }

    val status = buildString {
      append("Refreshed ${sessions.size} session")
      if (sessions.size != 1) append('s')
      append(" across ${devices.size} device")
      if (devices.size != 1) append('s')
    }
    publish(
      LeakSnapshot(
        sessions = sessions.sortedBy { it.app.applicationId },
        apps = apps,
        devices = devices,
        lastRefresh = Instant.now(),
        isRefreshing = false,
        status = status,
        error = null,
      )
    )

    if (newRecords.isNotEmpty()) {
      val content = if (newRecords.size == 1) {
        "New leak detected: ${newRecords.first().title}"
      } else {
        "${newRecords.size} new leak records detected"
      }
      Notifications.Bus.notify(
        com.intellij.notification.Notification("LeakCanary Plugin", "LeakCanary update", content, NotificationType.INFORMATION),
        project,
      )
    }
  }

  private fun publish(newSnapshot: LeakSnapshot) {
    snapshot = newSnapshot
    ApplicationManager.getApplication().invokeLater {
      listeners.forEach { it.snapshotUpdated(newSnapshot) }
    }
  }
}
