package com.achaclaude.models

import kotlinx.serialization.Serializable

@Serializable
data class ExecutionPlan(
    val id: String = java.util.UUID.randomUUID().toString(),
    val steps: MutableList<PlanStep> = mutableListOf(),
    val estimatedChanges: List<FileChange> = emptyList()
)

@Serializable
data class PlanStep(
    val id: String = java.util.UUID.randomUUID().toString(),
    val description: String,
    val type: StepType,
    val targetFiles: List<String> = emptyList(),
    var enabled: Boolean = true,
    var status: StepStatus = StepStatus.PENDING
)

@Serializable
enum class StepType {
    ANALYZE,
    EDIT,
    CREATE,
    DELETE,
    RUN_COMMAND,
    REFACTOR
}

@Serializable
enum class StepStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    SKIPPED
}

@Serializable
data class FileChange(
    val filePath: String,
    val changeType: ChangeType,
    val originalContent: String? = null,
    val proposedContent: String? = null,
    val diff: String? = null
)

@Serializable
enum class ChangeType {
    CREATE,
    MODIFY,
    DELETE,
    RENAME
}

@Serializable
data class DiffHunk(
    val startLine: Int,
    val endLine: Int,
    val originalLines: List<String>,
    val newLines: List<String>,
    val newContent: String
)
