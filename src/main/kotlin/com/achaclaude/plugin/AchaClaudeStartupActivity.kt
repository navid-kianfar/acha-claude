package com.achaclaude.plugin

import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.ClaudeCliService
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import kotlinx.coroutines.*

class AchaClaudeStartupActivity : ProjectActivity {

    private val logger = Logger.getInstance(AchaClaudeStartupActivity::class.java)

    override suspend fun execute(project: Project) {
        // Delay startup check to avoid blocking IDE initialization
        delay(2000)

        try {
            val settings = AchaClaudeSettings.getInstance()

            // Check configuration status in background with timeout
            val needsSetup = withContext(Dispatchers.IO) {
                withTimeoutOrNull(5000) {
                    val hasApiKey = settings.apiKey.isNotBlank()
                    val useCliMode = settings.state.useCliMode

                    if (useCliMode) {
                        // Check if CLI is available (this can be slow)
                        try {
                            val cliService = ClaudeCliService.getInstance(project)
                            !cliService.isCliAvailable()
                        } catch (e: Exception) {
                            logger.warn("Failed to check CLI availability", e)
                            true // Assume needs setup if check fails
                        }
                    } else {
                        !hasApiKey
                    }
                } ?: true // Timeout means needs setup
            }

            if (needsSetup) {
                val message = if (settings.state.useCliMode) {
                    "Welcome to AchaClaude! Claude CLI not found. Install it from claude.com/claude-code or configure an API key in Settings > Tools > AchaClaude."
                } else {
                    "Welcome to AchaClaude! Please configure your API key in Settings > Tools > AchaClaude to get started."
                }

                ApplicationManager.getApplication().invokeLater {
                    try {
                        NotificationGroupManager.getInstance()
                            .getNotificationGroup("AchaClaude")
                            .createNotification(
                                "AchaClaude",
                                message,
                                NotificationType.INFORMATION
                            )
                            .notify(project)
                    } catch (e: Exception) {
                        logger.warn("Failed to show notification", e)
                    }
                }
            }
        } catch (e: Exception) {
            logger.warn("Startup activity failed", e)
        }
    }
}
