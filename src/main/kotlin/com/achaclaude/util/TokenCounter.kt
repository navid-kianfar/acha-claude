package com.achaclaude.util

object TokenCounter {

    // Approximate token counting based on character/word ratios
    // This is a rough estimate - actual token counts depend on the tokenizer

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0

        // Rough estimate: ~4 characters per token for English text
        // Code tends to have more tokens per character due to symbols
        val charEstimate = text.length / 4

        // Alternative: word-based estimate (~1.3 tokens per word)
        val words = text.split(Regex("\\s+"))
        val wordEstimate = (words.size * 1.3).toInt()

        // Use the higher estimate for safety
        return maxOf(charEstimate, wordEstimate)
    }

    fun estimateTokensForMessages(messages: List<com.achaclaude.models.Message>): Int {
        var total = 0

        for (message in messages) {
            // Add overhead for message structure
            total += 4 // Role and formatting overhead

            // Count content tokens
            total += estimateTokens(message.content)

            // Count thinking tokens if present
            message.thinking?.let {
                total += estimateTokens(it)
            }
        }

        return total
    }

    fun formatTokenCount(tokens: Int): String {
        return when {
            tokens < 1000 -> "$tokens"
            tokens < 10000 -> String.format("%.1fk", tokens / 1000.0)
            else -> String.format("%.0fk", tokens / 1000.0)
        }
    }

    fun isNearLimit(tokens: Int, limit: Int = 200000): Boolean {
        return tokens > limit * 0.8
    }
}
