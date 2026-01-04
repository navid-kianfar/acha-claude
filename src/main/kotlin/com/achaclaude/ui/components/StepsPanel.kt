package com.achaclaude.ui.components

import com.achaclaude.models.Step
import com.achaclaude.models.StepStatus
import com.intellij.icons.AllIcons
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.*

class StepsPanel : JPanel() {

    private val stepsContainer = object : JPanel() {
        init {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            isOpaque = false
        }

        override fun paintComponent(g: Graphics) {
            super.paintComponent(g)
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.color = JBColor(Color(0xD0D0D0), Color(0x404040))
            g2.stroke = BasicStroke(1.5f)
            
            // Draw line between icons
            val children = components
            if (children.size > 1) {
                for (i in 0 until children.size - 1) {
                    val c1 = children[i] as? JPanel ?: continue
                    val c2 = children[i+1] as? JPanel ?: continue
                    
                    // The icon is roughly at (20, 10) in each step item
                    val x = 20
                    val y1 = c1.y + 16
                    val y2 = c2.y + 4
                    g2.drawLine(x, y1, x, y2)
                }
            }
            g2.dispose()
        }
    }

    private var isExpanded = false
    private val headerLabel = JBLabel("Steps").apply {
        font = font.deriveFont(Font.BOLD, 10f)
        foreground = JBColor.GRAY
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        icon = AllIcons.General.ChevronRight
    }

    init {
        layout = BorderLayout()
        isOpaque = false
        border = JBUI.Borders.empty(4, 0)

        val headerPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
            isOpaque = false
            add(headerLabel)
            addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    toggleExpanded()
                }
            })
        }

        add(headerPanel, BorderLayout.NORTH)
        add(stepsContainer, BorderLayout.CENTER)
        stepsContainer.isVisible = isExpanded
    }

    fun updateSteps(steps: List<Step>) {
        stepsContainer.removeAll()
        steps.forEach { step ->
            stepsContainer.add(createStepItem(step))
            stepsContainer.add(Box.createVerticalStrut(4))
        }
        headerLabel.text = "${steps.size} steps"
        revalidate()
        repaint()
    }

    private fun createStepItem(step: Step): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(2, 8)

            val iconLabel = JLabel().apply {
                icon = when (step.status) {
                    StepStatus.PENDING -> AllIcons.Actions.Pause
                    StepStatus.IN_PROGRESS -> AllIcons.Process.Step_1
                    StepStatus.COMPLETED -> AllIcons.General.InspectionsOK
                    StepStatus.FAILED -> AllIcons.General.Error
                    StepStatus.SKIPPED -> AllIcons.Actions.Cancel
                }
                preferredSize = Dimension(24, 24)
                horizontalAlignment = SwingConstants.CENTER
            }

            val titleLabel = JBLabel(step.title).apply {
                font = font.deriveFont(if (step.status == StepStatus.IN_PROGRESS) Font.BOLD else Font.PLAIN, 11f)
                foreground = when (step.status) {
                    StepStatus.FAILED -> JBColor.RED
                    StepStatus.IN_PROGRESS -> JBColor.foreground()
                    else -> JBColor.GRAY
                }
            }

            val itemHeader = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
                isOpaque = false
                add(iconLabel)
                add(titleLabel)
            }

            add(itemHeader, BorderLayout.NORTH)

            val detailsContent = JPanel().apply {
                layout = BoxLayout(this, BoxLayout.Y_AXIS)
                isOpaque = false
                border = JBUI.Borders.emptyLeft(32)
            }

            if (!step.details.isNullOrEmpty()) {
                val details = step.details
                when {
                    step.title.startsWith("Bash") || details.contains("IN >") -> {
                        detailsContent.add(createTerminalBlock(details))
                    }
                    step.title.startsWith("Edit") || details.contains("---") -> {
                        detailsContent.add(createDiffBlock(details))
                    }
                    else -> {
                        val text = JTextArea(details).apply {
                            isEditable = false
                            isOpaque = false
                            lineWrap = true
                            wrapStyleWord = true
                            font = font.deriveFont(10f)
                            foreground = JBColor.GRAY
                            border = JBUI.Borders.empty(2, 0)
                        }
                        detailsContent.add(text)
                    }
                }
                add(detailsContent, BorderLayout.CENTER)
            }
        }
    }

    private fun createTerminalBlock(content: String): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = true
            background = JBColor(Color(0x1E1E1E), Color(0x0F0F0F))
            border = JBUI.Borders.empty(8)
            
            val lines = content.lines()
            val textPanel = JPanel().apply {
                layout = BoxLayout(this, BoxLayout.Y_AXIS)
                isOpaque = false
                
                lines.forEach { line ->
                    val color = when {
                        line.trim().startsWith("IN >") -> Color(0x6BB3F8)
                        line.trim().startsWith("OUT >") -> Color(0xD0D0D0)
                        else -> Color(0xAAAAAA)
                    }
                    
                    add(JLabel(line).apply {
                        font = Font("JetBrains Mono", Font.PLAIN, 10)
                        foreground = JBColor(color, color)
                    })
                }
            }
            add(textPanel, BorderLayout.CENTER)
        }
    }

    private fun createDiffBlock(content: String): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = true
            background = JBColor(Color(0xF5F5F5), Color(0x1A1A1A))
            border = JBUI.Borders.empty(4)
            
            val lines = content.lines()
            val textPanel = JPanel().apply {
                layout = BoxLayout(this, BoxLayout.Y_AXIS)
                isOpaque = false
                
                lines.forEach { line ->
                    val bg = when {
                        line.startsWith("+") -> Color(0x2E, 0x7D, 0x32, 40)
                        line.startsWith("-") -> Color(0xC6, 0x28, 0x28, 40)
                        else -> null
                    }
                    
                    val p = JPanel(BorderLayout()).apply {
                        isOpaque = bg != null
                        background = bg
                        add(JLabel(line).apply {
                            font = Font("JetBrains Mono", Font.PLAIN, 10)
                            foreground = when {
                                line.startsWith("+") -> Color(0x4CAF50)
                                line.startsWith("-") -> Color(0xEF5350)
                                else -> JBColor.GRAY
                            }
                            border = JBUI.Borders.empty(1, 4)
                        })
                    }
                    add(p)
                }
            }
            add(textPanel, BorderLayout.CENTER)
        }
    }

    private fun toggleExpanded() {
        isExpanded = !isExpanded
        stepsContainer.isVisible = isExpanded
        headerLabel.icon = if (isExpanded) AllIcons.General.ChevronDown else AllIcons.General.ChevronRight
        revalidate()
        repaint()
    }
}
