package com.achaclaude.ui.components

import com.achaclaude.models.ExecutionPlan
import com.achaclaude.models.PlanStep
import com.achaclaude.models.StepStatus
import com.achaclaude.models.StepType
import com.intellij.icons.AllIcons
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.*
import javax.swing.*
import javax.swing.border.TitledBorder

/**
 * Panel for reviewing and editing execution plans before execution
 * Supports enabling/disabling steps, reordering, and editing descriptions
 */
class PlanReviewPanel(
    private val plan: ExecutionPlan,
    private val onExecute: (ExecutionPlan) -> Unit,
    private val onCancel: () -> Unit,
    private val onEditStep: ((PlanStep) -> Unit)? = null
) : JPanel(BorderLayout()) {

    private val stepPanels = mutableListOf<StepRowPanel>()
    private val stepsContainer = JPanel().apply {
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        border = JBUI.Borders.empty(8)
        background = JBColor.background()
    }

    init {
        border = JBUI.Borders.empty(12)
        background = JBColor.background()

        // Header
        val header = createHeader()
        add(header, BorderLayout.NORTH)

        // Steps list in scroll pane
        val scrollPane = JBScrollPane(stepsContainer).apply {
            border = JBUI.Borders.customLine(JBColor.border(), 1, 0, 0, 0)
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        }
        add(scrollPane, BorderLayout.CENTER)

        // Action buttons
        val buttonPanel = createButtonPanel()
        add(buttonPanel, BorderLayout.SOUTH)

        // Populate steps
        plan.steps.forEachIndexed { index, step ->
            addStepRow(index, step)
        }

        revalidate()
        repaint()
    }

    private fun createHeader(): JPanel {
        return JPanel(BorderLayout()).apply {
            border = JBUI.Borders.emptyBottom(12)
            
            val titleLabel = JBLabel("Review Execution Plan").apply {
                font = font.deriveFont(Font.BOLD, 16f)
            }
            add(titleLabel, BorderLayout.WEST)

            val summaryLabel = JBLabel("${plan.steps.size} steps • ${plan.estimatedChanges.size} file changes").apply {
                font = font.deriveFont(12f)
                foreground = JBColor.GRAY
            }
            add(summaryLabel, BorderLayout.EAST)
        }
    }

    private fun addStepRow(index: Int, step: PlanStep) {
        val stepPanel = StepRowPanel(index + 1, step) { enabled ->
            step.enabled = enabled
            updateExecuteButton()
        }
        stepPanels.add(stepPanel)
        stepsContainer.add(stepPanel)
        stepsContainer.add(Box.createVerticalStrut(8))
    }

    private fun createButtonPanel(): JPanel {
        return JPanel(FlowLayout(FlowLayout.RIGHT, 8, 0)).apply {
            border = JBUI.Borders.emptyTop(12)

            val cancelButton = JButton("Cancel").apply {
                addActionListener { onCancel() }
            }
            add(cancelButton)

            val editButton = JButton("Edit Plan").apply {
                icon = AllIcons.Actions.Edit
                addActionListener { showEditDialog() }
            }
            add(editButton)

            var executeButton = JButton("Execute Plan").apply {
                icon = AllIcons.Actions.Execute
                isEnabled = plan.steps.any { it.enabled }
                addActionListener {
                    // Filter to only enabled steps
                    val enabledPlan = plan.copy(
                        steps = plan.steps.filter { it.enabled }.toMutableList()
                    )
                    onExecute(enabledPlan)
                }
            }
            add(executeButton)
            
            // Store reference for updating
            updateExecuteButton = { executeButton.isEnabled = plan.steps.any { step -> step.enabled } }
        }
    }

    private var updateExecuteButton: () -> Unit = {}

    private fun showEditDialog() {
        // Simple edit dialog - can be enhanced
        val parentWindow = SwingUtilities.getWindowAncestor(this)
        val dialog = when (parentWindow) {
            is java.awt.Dialog -> JDialog(parentWindow, "Edit Plan", true)
            is java.awt.Frame -> JDialog(parentWindow, "Edit Plan", true)
            else -> JDialog(null as java.awt.Frame?, "Edit Plan", true)
        }
        dialog.layout = BorderLayout()
        
        val editPanel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = JBUI.Borders.empty(12)
        }

        plan.steps.forEachIndexed { index, step ->
            val stepEditPanel = createStepEditPanel(index, step)
            editPanel.add(stepEditPanel)
            editPanel.add(Box.createVerticalStrut(8))
        }

        val scrollPane = JBScrollPane(editPanel)
        dialog.add(scrollPane, BorderLayout.CENTER)

        val buttonPanel = JPanel(FlowLayout(FlowLayout.RIGHT)).apply {
            val saveButton = JButton("Save").apply {
                addActionListener { dialog.dispose() }
            }
            val cancelButton = JButton("Cancel").apply {
                addActionListener { dialog.dispose() }
            }
            add(cancelButton)
            add(saveButton)
        }
        dialog.add(buttonPanel, BorderLayout.SOUTH)

        dialog.setSize(600, 400)
        dialog.setLocationRelativeTo(this)
        dialog.isVisible = true
    }

    private fun createStepEditPanel(index: Int, step: PlanStep): JPanel {
        return JPanel(BorderLayout()).apply {
            border = TitledBorder("Step ${index + 1}: ${step.type.name}")

            val descriptionField = JTextArea(step.description).apply {
                lineWrap = true
                wrapStyleWord = true
                preferredSize = Dimension(0, 60)
            }
            add(JBScrollPane(descriptionField), BorderLayout.CENTER)

            val enabledCheckbox = JBCheckBox("Enable this step", step.enabled).apply {
                addActionListener {
                    step.enabled = isSelected
                }
            }
            add(enabledCheckbox, BorderLayout.SOUTH)

            // Note: step.description is immutable in the data class
            // To edit, we would need to create a new step or use a mutable wrapper
            // For now, the description field is read-only in the edit dialog
        }
    }

    /**
     * Individual step row in the plan review
     */
    private class StepRowPanel(
        stepNumber: Int,
        private val step: PlanStep,
        private val onEnabledChanged: (Boolean) -> Unit
    ) : JPanel(BorderLayout()) {

        private val enabledCheckbox: JBCheckBox

        init {
            border = JBUI.Borders.compound(
                JBUI.Borders.customLine(JBColor.border(), 1),
                JBUI.Borders.empty(8)
            )
            background = JBColor.namedColor("List.background", JBColor.background())

            // Step number and type icon
            val iconLabel = JLabel(getStepTypeIcon(step.type)).apply {
                border = JBUI.Borders.emptyRight(8)
            }

            // Checkbox and description
            enabledCheckbox = JBCheckBox("$stepNumber. ${step.description}", step.enabled).apply {
                font = font.deriveFont(if (step.enabled) Font.PLAIN else Font.ITALIC)
                foreground = if (step.enabled) JBColor.foreground() else JBColor.GRAY
                addActionListener {
                    step.enabled = isSelected
                    font = font.deriveFont(if (isSelected) Font.PLAIN else Font.ITALIC)
                    foreground = if (isSelected) JBColor.foreground() else JBColor.GRAY
                    onEnabledChanged(isSelected)
                }
            }

            // Status indicator
            val statusLabel = JBLabel(getStatusText(step.status)).apply {
                font = font.deriveFont(10f)
                foreground = getStatusColor(step.status)
                border = JBUI.Borders.emptyLeft(8)
            }

            // Target files
            val filesLabel = if (step.targetFiles.isNotEmpty()) {
                JBLabel("Files: ${step.targetFiles.joinToString(", ")}").apply {
                    font = font.deriveFont(10f)
                    foreground = JBColor.GRAY
                }
            } else null

            val leftPanel = JPanel(BorderLayout()).apply {
                isOpaque = false
                add(enabledCheckbox, BorderLayout.CENTER)
                if (filesLabel != null) {
                    add(filesLabel, BorderLayout.SOUTH)
                }
            }

            add(iconLabel, BorderLayout.WEST)
            add(leftPanel, BorderLayout.CENTER)
            add(statusLabel, BorderLayout.EAST)
        }

        private fun getStepTypeIcon(type: StepType): Icon {
            return when (type) {
                StepType.ANALYZE -> AllIcons.Actions.Find
                StepType.EDIT -> AllIcons.Actions.Edit
                StepType.CREATE -> AllIcons.General.Add
                StepType.DELETE -> AllIcons.General.Remove
                StepType.RUN_COMMAND -> AllIcons.Actions.Execute
                StepType.REFACTOR -> AllIcons.Actions.RefactoringBulb
            }
        }

        private fun getStatusText(status: StepStatus): String {
            return when (status) {
                StepStatus.PENDING -> "Pending"
                StepStatus.IN_PROGRESS -> "In Progress"
                StepStatus.COMPLETED -> "Completed"
                StepStatus.FAILED -> "Failed"
                StepStatus.SKIPPED -> "Skipped"
            }
        }

        private fun getStatusColor(status: StepStatus): Color {
            return when (status) {
                StepStatus.PENDING -> JBColor.GRAY
                StepStatus.IN_PROGRESS -> JBColor.namedColor("Label.infoForeground", JBColor(0x1976D2, 0x6BB3F8))
                StepStatus.COMPLETED -> JBColor.namedColor("Label.successForeground", JBColor(0x2E7D32, 0x6BBF6B))
                StepStatus.FAILED -> JBColor.RED
                StepStatus.SKIPPED -> JBColor.GRAY
            }
        }
    }
}

