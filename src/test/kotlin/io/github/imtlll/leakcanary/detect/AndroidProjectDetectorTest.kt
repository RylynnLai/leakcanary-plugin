package io.github.imtlll.leakcanary.detect

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndroidProjectDetectorTest {
  @Test
  fun `detects app ids from gradle and manifest`() {
    val root = Files.createTempDirectory("android-project-detector")
    val appDir = Files.createDirectories(root.resolve("app/src/main"))
    Files.writeString(
      root.resolve("app/build.gradle.kts"),
      """
      android {
        namespace = "com.example.namespace"
        defaultConfig {
          applicationId = "com.example.realapp"
        }
      }
      """.trimIndent(),
    )
    Files.writeString(
      appDir.resolve("AndroidManifest.xml"),
      """<manifest package="com.example.manifest" />""",
    )

    val apps = AndroidProjectDetector().detectApps(root)

    assertEquals("com.example.manifest", apps.first().applicationId)
    assertTrue(apps.any { it.applicationId == "com.example.realapp" })
  }
}
