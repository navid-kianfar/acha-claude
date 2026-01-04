package com.achaclaude.plugin

import com.achaclaude.services.AchaClaudeSettings
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

class AchaClaudeStartupActivity : ProjectActivity {

    override suspend fun execute(project: Project) {
        val settings = AchaClaudeSettings.getInstance()

        // Check if API key is configured
        if (settings.apiKey.isBlank()) {
            NotificationGroupManager.getInstance()
                .getNotificationGroup("AchaClaude")
                .createNotification(
                    "AchaClaude",
                    "Welcome to AchaClaude! Please configure your API key in Settings > Tools > AchaClaude to get started.",
                    NotificationType.INFORMATION
                )
                .notify(project)
        }
    }
}
