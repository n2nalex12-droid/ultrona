package com.ultron.app.providers

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Native adapter for the Anthropic Messages API.
 *
 * POST {baseUrl}/messages
 * Headers: x-api-key, anthropic-version: 2023-06-01
 * Body: {model, max_tokens, system, messages}
 */
class AnthropicProvider(private val spec: ProviderSpec) : ChatProvider {

    override suspend fun chat(config: ProviderConfig, request: ChatRequest): Result<String> =
        runProviderCall {
            if (config.apiKey.isBlank()) {
                throw ProviderException(
                    "No ${spec.keyLabel.lowercase()} is saved for ${spec.displayName}. " +
                        "Open Settings, paste the key, and press Save."
                )
            }
            val base = requireBaseUrl(config)
            val url = if (base.endsWith("/messages")) base else "$base/messages"
            val payload = buildPayload(config, request)
            val headers = mapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json",
                "x-api-key" to config.apiKey,
                "anthropic-version" to ANTHROPIC_VERSION
            )
            val body = executeJson(url, headers, payload)
            parseReply(body)
        }

    private fun buildPayload(config: ProviderConfig, request: ChatRequest): String {
        // Anthropic needs alternating user / assistant turns. Merge adjacent messages with the same role.
        val merged = mutableListOf<Pair<String, String>>()
        request.messages
            .filter { it.role != ChatMessage.ROLE_SYSTEM }
            .forEach { message ->
                val role = if (message.role == ChatMessage.ROLE_ASSISTANT) {
                    ChatMessage.ROLE_ASSISTANT
                } else {
                    ChatMessage.ROLE_USER
                }
                val last = merged.lastOrNull()
                if (last != null && last.first == role) {
                    merged[merged.lastIndex] = role to (last.second + "\n\n" + message.content)
                } else {
                    merged.add(role to message.content)
                }
            }
        if (merged.isEmpty()) {
            merged.add(ChatMessage.ROLE_USER to request.systemPrompt.ifBlank { "Hello" })
        }
        if (merged.first().first != ChatMessage.ROLE_USER) {
            merged.add(0, ChatMessage.ROLE_USER to "Continue.")
        }

        val messages = buildJsonArray {
            merged.forEach { (role, content) ->
                add(
                    buildJsonObject {
                        put("role", role)
                        put("content", content)
                    }
                )
            }
        }
        return buildJsonObject {
            put("model", config.model)
            put("max_tokens", request.maxTokens)
            put("temperature", request.temperature.coerceIn(0.0, 1.0))
            if (request.systemPrompt.isNotBlank()) {
                put("system", request.systemPrompt)
            }
            put("messages", messages)
        }.toString()
    }

    private fun parseReply(raw: String): String {
        val root = runCatching { providerJson.parseToJsonElement(raw).jsonObject }.getOrElse {
            throw ProviderException("${spec.displayName} sent a response that is not JSON: ${raw.take(240)}")
        }
        val error = root["error"]
        if (error != null) {
            val message = (error as? JsonObject)?.get("message").textOrNull() ?: error.textOrNull() ?: error.toString()
            throw ProviderException(message)
        }
        val content = root["content"] as? JsonArray
            ?: throw ProviderException("${spec.displayName} sent no content. Response: ${raw.take(240)}")
        val text = content.joinToString("") { block ->
            val obj = block as? JsonObject
            if (obj != null && obj["type"].textOrNull() == "text") obj["text"].textOrNull().orEmpty() else ""
        }.trim()
        if (text.isBlank()) {
            val stopReason = root["stop_reason"].textOrNull()
            val suffix = if (stopReason != null) " (stop reason: $stopReason)" else ""
            throw ProviderException("${spec.displayName} returned an empty answer$suffix.")
        }
        return text
    }

    companion object {
        private const val ANTHROPIC_VERSION = "2023-06-01"
    }
}
