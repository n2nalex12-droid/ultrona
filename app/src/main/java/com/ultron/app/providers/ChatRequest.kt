package com.ultron.app.providers

/** One chat message. Roles: "system", "user", "assistant". */
data class ChatMessage(
    val role: String,
    val content: String
) {
    companion object {
        const val ROLE_SYSTEM = "system"
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"

        fun system(content: String) = ChatMessage(ROLE_SYSTEM, content)
        fun user(content: String) = ChatMessage(ROLE_USER, content)
        fun assistant(content: String) = ChatMessage(ROLE_ASSISTANT, content)
    }
}

/** A provider-independent chat completion request. */
data class ChatRequest(
    val model: String,
    val systemPrompt: String = "",
    val messages: List<ChatMessage>,
    val maxTokens: Int = 600,
    val temperature: Double = 0.2
)

/** Resolved connection values for one request. [baseUrl] already includes any user override. */
data class ProviderConfig(
    val providerId: String,
    val apiKey: String,
    val model: String,
    val baseUrl: String
)
