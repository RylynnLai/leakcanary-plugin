package io.github.imtlll.leakcanary.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LeakArtifactParserTest {
  private val parser = LeakArtifactParser()

  @Test
  fun `parses leak record from logcat block`() {
    val logcat = """
      04-08 13:10:00.123  1000  1001 D/LeakCanary: Heap Analysis
      04-08 13:10:00.124  1000  1001 D/LeakCanary: ┬───
      04-08 13:10:00.124  1000  1001 D/LeakCanary: │ GC Root: Local variable in native code
      04-08 13:10:00.124  1000  1001 D/LeakCanary: │ com.example.feature.LeakingActivity instance
      04-08 13:10:00.124  1000  1001 D/LeakCanary: │ Leaking: YES (ObjectWatcher was watching this because com.example.feature.LeakingActivity received Activity#onDestroy() callback)
    """.trimIndent()

    val records = parser.parseLogcat(logcat)

    assertEquals(1, records.size)
    assertEquals("LeakingActivity", records.first().title)
    assertTrue(records.first().sourceHints.any { it.fqcn == "com.example.feature.LeakingActivity" })
  }

  @Test
  fun `deduplicated title falls back when no app class is found`() {
    val text = """
      Heap Analysis
      retained heap bytes: 128 KB
    """.trimIndent()

    val records = parser.parseText(text, artifact = null)

    assertEquals(1, records.size)
    assertEquals("LeakCanary report", records.first().title)
    assertEquals("128 KB", records.first().retainedHeap)
  }
}
