package io.github.imtlll.leakcanary.parser

import io.github.imtlll.leakcanary.model.LeakArtifact
import io.github.imtlll.leakcanary.model.LeakRecord
import io.github.imtlll.leakcanary.model.LeakTraceNode
import io.github.imtlll.leakcanary.model.SourceHint
import java.security.MessageDigest

class LeakArtifactParser {

  fun parseLogcat(text: String): List<LeakRecord> {
    val normalized = text.lineSequence()
      .map(::stripLogcatPrefix)
      .joinToString("\n")
    return parseText(normalized, artifact = null)
  }

  fun parseText(text: String, artifact: LeakArtifact?): List<LeakRecord> {
    val blocks = extractBlocks(text)
    if (blocks.isEmpty()) return emptyList()

    return blocks.map { block ->
      val hints = extractSourceHints(block)
      val trace = extractTrace(block)
      val title = buildTitle(hints, trace)
      LeakRecord(
        id = sha1(block),
        title = title,
        summary = block.lineSequence().firstOrNull { it.isNotBlank() } ?: "LeakCanary report",
        rawText = block,
        sourceHints = hints,
        trace = trace,
        signature = sha1(block),
        retainedHeap = RETAINED_REGEX.find(block)?.groupValues?.get(1),
        artifact = artifact,
      )
    }
  }

  private fun extractBlocks(text: String): List<String> {
    val lines = text.lines()
    val primaryStarts = lines.indices.filter { lines[it].contains("┬───") }
    val starts = if (primaryStarts.isNotEmpty()) {
      primaryStarts
    } else {
      lines.indices.filter { index ->
        val line = lines[index]
        line.contains("GC Root:") || line.contains("Heap Analysis") || line.contains(" retained ")
      }
    }

    if (starts.isEmpty()) {
      return if (text.contains("LeakCanary")) listOf(text.trim()).filter { it.isNotEmpty() } else emptyList()
    }

    return starts.mapIndexed { i, start ->
      val endExclusive = starts.getOrNull(i + 1) ?: lines.size
      lines.subList((start - 2).coerceAtLeast(0), endExclusive)
        .joinToString("\n")
        .trim()
    }.distinct()
  }

  private fun extractSourceHints(block: String): List<SourceHint> {
    return FQCN_REGEX.findAll(block)
      .map { it.value.removeSuffix(".") }
      .filterNot { fqcn ->
        fqcn.startsWith("java.") ||
          fqcn.startsWith("kotlin.") ||
          fqcn.startsWith("android.") ||
          fqcn.startsWith("androidx.") ||
          fqcn.startsWith("leakcanary.") ||
          fqcn.startsWith("shark.")
      }
      .distinct()
      .take(8)
      .mapIndexed { index, fqcn -> SourceHint(fqcn = fqcn, confidence = 100 - index * 10) }
      .toList()
  }

  private fun extractTrace(block: String): List<LeakTraceNode> {
    return block.lineSequence()
      .map(String::trim)
      .filter { it.contains("instance of") || it.contains("Leaking:") || it.contains("↓") || it.contains("╰→") }
      .mapNotNull { line ->
        val fqcn = FQCN_REGEX.find(line)?.value ?: return@mapNotNull null
        val field = FIELD_REGEX.find(line)?.groupValues?.get(1)
        val suspect = if (line.contains("Leaking: YES")) 100 else if (line.contains("UNKNOWN")) 50 else 10
        LeakTraceNode(className = fqcn, fieldName = field, labels = labels(line), suspectLevel = suspect)
      }
      .toList()
  }

  private fun buildTitle(hints: List<SourceHint>, trace: List<LeakTraceNode>): String {
    return hints.firstOrNull()?.fqcn?.substringAfterLast('.')
      ?: trace.firstOrNull()?.className?.substringAfterLast('.')
      ?: "LeakCanary report"
  }

  private fun labels(line: String): List<String> {
    return buildList {
      if (line.contains("Leaking: YES")) add("leaking")
      if (line.contains("Leaking: NO")) add("not-leaking")
      if (line.contains("UNKNOWN")) add("unknown")
    }
  }

  private fun stripLogcatPrefix(line: String): String {
    return line.replace(LOGCAT_PREFIX_REGEX, "")
  }

  private fun sha1(value: String): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(value.toByteArray())
    return digest.joinToString("") { "%02x".format(it) }
  }

  private companion object {
    val LOGCAT_PREFIX_REGEX = Regex("""^\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d+\s+\d+\s+\d+\s+[VDIWEAF]/LeakCanary:\s?""")
    val FQCN_REGEX = Regex("""[A-Za-z_]\w*(?:\.[A-Za-z_]\w*){2,}""")
    val FIELD_REGEX = Regex("""\.(\w+)\b""")
    val RETAINED_REGEX = Regex("""retained\s+heap\s+bytes?\s*[:=]\s*([^\n]+)""", RegexOption.IGNORE_CASE)
  }
}
