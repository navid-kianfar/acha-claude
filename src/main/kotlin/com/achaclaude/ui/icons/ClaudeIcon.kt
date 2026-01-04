package com.achaclaude.ui.icons

import com.intellij.openapi.util.IconLoader
import com.intellij.ui.JBColor
import com.intellij.util.IconUtil
import java.awt.Color
import javax.swing.Icon

/**
 * Theme-aware Claude icon provider
 * - Dark mode: Uses IDE icon color (default gray/white)
 * - Light mode: Uses modern purple (#9B6DFF)
 * - Transparent background, no padding
 */
object ClaudeIcon {
    
    private val iconBase: Icon by lazy {
        IconLoader.getIcon("/icons/claude.svg", ClaudeIcon::class.java)
    }
    
    /**
     * Get theme-aware Claude icon
     * In dark mode: uses white color (like AllIcons.General.Add)
     * In light mode: uses modern purple
     */
    fun getIcon(): Icon {
        return if (JBColor.isBright()) {
            // Light mode: colorize with modern purple
            try {
                IconUtil.colorize(iconBase, Color(155, 109, 255)) // #9B6DFF
            } catch (e: Exception) {
                iconBase
            }
        } else {
            // Dark mode: colorize with white (like IDE icons)
            try {
                IconUtil.colorize(iconBase, Color.WHITE)
            } catch (e: Exception) {
                iconBase
            }
        }
    }
    
    /**
     * Get base icon without colorization (for tool window)
     * Tool window icons are automatically theme-aware
     */
    fun getBaseIcon(): Icon = iconBase
}

