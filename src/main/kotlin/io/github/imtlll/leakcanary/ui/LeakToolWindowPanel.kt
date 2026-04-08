package io.github.imtlll.leakcanary.ui

import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.project.Project
import com.intellij.ui.ColoredTreeCellRenderer
import com.intellij.ui.JBSplitter
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.treeStructure.Tree
import io.github.imtlll.leakcanary.model.LeakArtifact
import io.github.imtlll.leakcanary.model.LeakRecord
import io.github.imtlll.leakcanary.model.LeakSession
import io.github.imtlll.leakcanary.model.LeakSnapshot
import io.github.imtlll.leakcanary.navigation.SourceNavigator
import io.github.imtlll.leakcanary.service.LeakReportService
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.JButton
import javax.swing.JPanel
import javax.swing.JTree
import javax.swing.event.TreeSelectionEvent
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel

class LeakToolWindowPanel(
  private val project: Project,
  private val service: LeakReportService,
) : JPanel(BorderLayout()), Disposable, LeakReportService.Listener {

  private val treeRoot = DefaultMutableTreeNode("LeakCanary")
  private val treeModel = DefaultTreeModel(treeRoot)
  private val tree = Tree(treeModel)
  private val detailArea = JBTextArea()
  private val statusLabel = JBLabel(service.currentSnapshot().status)
  private val navigator = SourceNavigator(project)

  private var selectedRecord: LeakRecord? = null
  private var selectedArtifact: LeakArtifact? = null

  init {
    val toolbarGroup = DefaultActionGroup().apply {
      add(ActionManager.getInstance().getAction("LeakCanary.RefreshReports"))
    }
    val toolbar = ActionManager.getInstance().createActionToolbar("LeakCanaryToolbar", toolbarGroup, true)
    toolbar.targetComponent = this

    val openSourceButton = JButton("Open Source").apply {
      addActionListener { selectedRecord?.let(navigator::openSource) }
    }
    val openArtifactButton = JButton("Open Artifact").apply {
      addActionListener {
        selectedRecord?.artifact?.let(navigator::openArtifact)
          ?: selectedArtifact?.let(navigator::openArtifact)
      }
    }

    val header = JPanel(BorderLayout()).apply {
      add(toolbar.component, BorderLayout.WEST)
      add(JPanel(FlowLayout(FlowLayout.RIGHT, 8, 0)).apply {
        add(openSourceButton)
        add(openArtifactButton)
      }, BorderLayout.EAST)
    }

    tree.isRootVisible = false
    tree.cellRenderer = object : ColoredTreeCellRenderer() {
      override fun customizeCellRenderer(
        tree: JTree,
        value: Any?,
        selected: Boolean,
        expanded: Boolean,
        leaf: Boolean,
        row: Int,
        hasFocus: Boolean,
      ) {
        val node = value as? DefaultMutableTreeNode ?: return
        when (val payload = node.userObject) {
          is LeakSession -> append("${payload.device.serial} / ${payload.app.applicationId}", SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES)
          is LeakRecord -> {
            append(payload.title, SimpleTextAttributes.REGULAR_ATTRIBUTES)
            append("  ${payload.sourceHints.firstOrNull()?.fqcn ?: ""}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
          }
          is LeakArtifact -> append(payload.localPath.fileName.toString(), SimpleTextAttributes.GRAY_ATTRIBUTES)
          else -> append(payload.toString(), SimpleTextAttributes.REGULAR_ATTRIBUTES)
        }
      }
    }
    tree.addTreeSelectionListener(::onSelectionChanged)

    detailArea.isEditable = false
    detailArea.lineWrap = true
    detailArea.wrapStyleWord = true

    val split = JBSplitter("LeakCanaryAssistant.Splitter", 0.35f).apply {
      firstComponent = ScrollPaneFactory.createScrollPane(tree)
      secondComponent = JBScrollPane(detailArea)
    }

    add(header, BorderLayout.NORTH)
    add(split, BorderLayout.CENTER)
    add(statusLabel, BorderLayout.SOUTH)

    service.addListener(this)
    snapshotUpdated(service.currentSnapshot())
  }

  override fun snapshotUpdated(snapshot: LeakSnapshot) {
    statusLabel.text = snapshot.status + (snapshot.error?.let { " ($it)" } ?: "")
    treeRoot.removeAllChildren()

    snapshot.sessions.forEach { session ->
      val sessionNode = DefaultMutableTreeNode(session)
      session.records.forEach { record ->
        val recordNode = DefaultMutableTreeNode(record)
        record.artifact?.let { recordNode.add(DefaultMutableTreeNode(it)) }
        sessionNode.add(recordNode)
      }
      if (session.records.isEmpty()) {
        session.artifacts.forEach { sessionNode.add(DefaultMutableTreeNode(it)) }
      }
      treeRoot.add(sessionNode)
    }

    if (snapshot.sessions.isEmpty()) {
      treeRoot.add(DefaultMutableTreeNode("No LeakCanary results found"))
    }

    treeModel.reload()
    for (row in 0 until tree.rowCount) tree.expandRow(row)
  }

  private fun onSelectionChanged(event: TreeSelectionEvent) {
    val node = event.path?.lastPathComponent as? DefaultMutableTreeNode ?: return
    selectedRecord = null
    selectedArtifact = null

    when (val payload = node.userObject) {
      is LeakRecord -> {
        selectedRecord = payload
        detailArea.text = buildRecordDetails(payload)
      }
      is LeakArtifact -> {
        selectedArtifact = payload
        detailArea.text = buildArtifactDetails(payload)
      }
      is LeakSession -> {
        detailArea.text = buildSessionDetails(payload)
      }
      else -> {
        detailArea.text = payload.toString()
      }
    }
  }

  private fun buildSessionDetails(session: LeakSession): String = buildString {
    appendLine("Device: ${session.device.serial} ${session.device.model}")
    appendLine("Application: ${session.app.applicationId}")
    appendLine("Updated: ${session.updatedAt}")
    appendLine("Leak records: ${session.records.size}")
    appendLine("Artifacts: ${session.artifacts.size}")
  }

  private fun buildRecordDetails(record: LeakRecord): String = buildString {
    appendLine(record.title)
    appendLine()
    appendLine("Signature: ${record.signature}")
    record.retainedHeap?.let { appendLine("Retained heap: $it") }
    if (record.sourceHints.isNotEmpty()) {
      appendLine("Source hints:")
      record.sourceHints.forEach { appendLine(" - ${it.fqcn}") }
      appendLine()
    }
    appendLine(record.rawText.trim())
  }

  private fun buildArtifactDetails(artifact: LeakArtifact): String = buildString {
    appendLine("Local path: ${artifact.localPath}")
    appendLine("Kind: ${artifact.kind}")
    appendLine("Captured: ${artifact.capturedAt}")
    artifact.remotePath?.let { appendLine("Remote path: $it") }
  }

  override fun dispose() {
    service.removeListener(this)
  }
}
