import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
  kotlin("jvm") version "2.3.0-Beta1"
  id("org.jetbrains.intellij.platform") version "2.10.2"
}

group = "io.github.imtlll"
version = "0.1.0"

val androidStudioPath = providers.gradleProperty("androidStudioPath")

repositories {
  mavenCentral()
  intellijPlatform {
    defaultRepositories()
  }
}

dependencies {
  intellijPlatform {
    local(androidStudioPath)
    bundledPlugin("com.intellij.java")
    bundledPlugin("org.jetbrains.android")
    testFramework(TestFrameworkType.Platform)
  }

  testImplementation(kotlin("test-junit"))
  testImplementation("junit:junit:4.13.2")
}

kotlin {
  jvmToolchain(17)
}

intellijPlatform {
  pluginConfiguration {
    name = "LeakCanary Assistant"
    description = """
      Android Studio plugin that pulls LeakCanary findings from connected devices,
      caches raw artifacts, and shows leak traces with source navigation.
    """.trimIndent()
    version = project.version.toString()
    ideaVersion {
      sinceBuild = "253.30387.90"
      untilBuild = "253.*"
    }
  }
}

tasks {
  test {
    useJUnit()
  }

  wrapper {
    gradleVersion = "8.13"
    distributionType = Wrapper.DistributionType.BIN
  }
}
