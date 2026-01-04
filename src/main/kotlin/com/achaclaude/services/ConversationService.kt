package com.achaclaude.services

import com.achaclaude.models.Conversation
import com.achaclaude.models.Message
import com.achaclaude.models.MessageRole
import com.achaclaude.models.ConversationSummary
import com.achaclaude.models.toSummary
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.project.Project
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Service(Service.Level.PROJECT)
@State(
    name = "AchaClaudeConversations",
    storages = [Storage("acha-claude-conversations.xml")]
)
class ConversationService(private val project: Project) : PersistentStateComponent<ConversationService.State> {

    private val logger = com.intellij.openapi.diagnostic.Logger.getInstance(ConversationService::class.java)

    @Serializable
    data class State(
        var conversationsJson: String = "[]",
        var currentConversationId: String? = null
    )

    private var myState = State()
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private var conversations: MutableList<Conversation> = mutableListOf()
    private var currentConversation: Conversation? = null

    private val listeners = mutableListOf<ConversationListener>()

    override fun getState(): State {
        // Only save non-empty conversations to avoid clutter
        val conversationsToSave = conversations.filter { it.messages.isNotEmpty() }
        myState.conversationsJson = json.encodeToString(conversationsToSave)
        myState.currentConversationId = currentConversation?.id
        logger.info("Saving ${conversationsToSave.size} conversations for project: ${project.name}")
        return myState
    }

    override fun loadState(state: State) {
        myState = state
        try {
            conversations = json.decodeFromString<MutableList<Conversation>>(state.conversationsJson)
            logger.info("Loaded ${conversations.size} conversations for project: ${project.name}")

            // Restore current conversation
            currentConversation = state.currentConversationId?.let { id ->
                conversations.find { it.id == id }
            }

            // If current conversation not found, use most recent non-empty one
            if (currentConversation == null && conversations.isNotEmpty()) {
                currentConversation = conversations
                    .filter { it.messages.isNotEmpty() }
                    .maxByOrNull { it.updatedAt }
                    ?: conversations.firstOrNull()
            }

            if (currentConversation != null) {
                logger.info("Restored current conversation: ${currentConversation?.title} (${currentConversation?.id})")
            }
        } catch (e: Exception) {
            logger.error("Failed to load conversations for project: ${project.name}", e)
            conversations = mutableListOf()
            currentConversation = null
        }
    }

    fun createConversation(systemPrompt: String? = null): Conversation {
        val conversation = Conversation(systemPrompt = systemPrompt)
        conversations.add(0, conversation)
        currentConversation = conversation
        notifyConversationCreated(conversation)
        return conversation
    }

    fun getCurrentConversation(): Conversation? = currentConversation

    fun setCurrentConversation(conversation: Conversation) {
        currentConversation = conversation
        notifyConversationChanged(conversation)
    }

    fun getConversation(id: String): Conversation? {
        return conversations.find { it.id == id }
    }

    fun getAllConversations(): List<Conversation> = conversations.toList()

    fun getConversationSummaries(): List<ConversationSummary> {
        return conversations.map { it.toSummary() }
    }

    fun addMessage(conversationId: String, message: Message) {
        val conversation = getConversation(conversationId) ?: return
        conversation.addMessage(message)

        // Update title after first user message
        if (conversation.messages.size == 1 && message.role == MessageRole.USER) {
            conversation.title = conversation.generateTitle()
        }

        notifyMessageAdded(conversation, message)
    }

    fun addMessageToCurrent(message: Message) {
        currentConversation?.let { conversation ->
            addMessage(conversation.id, message)
        }
    }

    fun deleteConversation(id: String) {
        val conversation = conversations.find { it.id == id } ?: return
        conversations.remove(conversation)

        if (currentConversation?.id == id) {
            currentConversation = conversations.firstOrNull()
        }

        notifyConversationDeleted(conversation)
    }

    fun clearCurrentConversation() {
        currentConversation?.messages?.clear()
        currentConversation?.let { notifyConversationCleared(it) }
    }

    fun searchConversations(query: String): List<Conversation> {
        val lowerQuery = query.lowercase()
        return conversations.filter { conversation ->
            conversation.title.lowercase().contains(lowerQuery) ||
            conversation.messages.any { it.content.lowercase().contains(lowerQuery) }
        }
    }

    // Listener management
    fun addListener(listener: ConversationListener) {
        listeners.add(listener)
    }

    fun removeListener(listener: ConversationListener) {
        listeners.remove(listener)
    }

    private fun notifyConversationCreated(conversation: Conversation) {
        listeners.forEach { it.onConversationCreated(conversation) }
    }

    private fun notifyConversationChanged(conversation: Conversation) {
        listeners.forEach { it.onConversationChanged(conversation) }
    }

    private fun notifyMessageAdded(conversation: Conversation, message: Message) {
        listeners.forEach { it.onMessageAdded(conversation, message) }
    }

    private fun notifyConversationDeleted(conversation: Conversation) {
        listeners.forEach { it.onConversationDeleted(conversation) }
    }

    private fun notifyConversationCleared(conversation: Conversation) {
        listeners.forEach { it.onConversationCleared(conversation) }
    }

    interface ConversationListener {
        fun onConversationCreated(conversation: Conversation) {}
        fun onConversationChanged(conversation: Conversation) {}
        fun onMessageAdded(conversation: Conversation, message: Message) {}
        fun onConversationDeleted(conversation: Conversation) {}
        fun onConversationCleared(conversation: Conversation) {}
    }

    companion object {
        private const val MAX_STORED_CONVERSATIONS = 100

        fun getInstance(project: Project): ConversationService {
            return project.getService(ConversationService::class.java)
        }
    }
}
