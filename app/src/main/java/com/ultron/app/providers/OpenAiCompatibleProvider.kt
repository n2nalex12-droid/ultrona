package com.ultron.app.providers

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * HTTP client for every provider that speaks the OpenAI chat completions format:
 * POST {baseUrl}/chat/completions with {"model", "messages", "max_tokens", "temperature"}.
 *
 * Also handles these variants:
 *  - Azure OpenAI: adds ?api-version=... and sends the key in an "api-key" header.
 *  - Header-auth providers: sends the key in the header named by [ProviderSpec.authHeaderName].
 *  - Keyless local providers (Ollama, LM Studio): sends no auth header.
 *  - OpenRouter: adds the optional HTTP-Referer and X-Title headers.
 */
class OpenAiCompatibleProvider(private val spec: ProviderSpec) : ChatProvider {

    override suspend fun chat(config: ProviderConfig, request: ChatRequest): Result<String> =
        runProviderCall {
            if (spec.requiresApiKey && config.apiKey.isBlank()) {
                throw ProviderException(
                    "No ${spec.keyLabel.lowercase()} is saved for ${spec.displayName}. " +
                        "Open Settings, paste the key, and press Save."
                )
            }
            val base = requireBaseUrl(config)
            val url = buildUrl(base)
            val payload = buildPayload(config, request)
            val headers = buildHeaders(config)
            val body = executeJson(url, headers, payload)
            parseReply(body)
        }

    private fun buildUrl(base: String): String {
        if (spec.protocol != ProviderProtocol.AZURE) {
            return "$base/chat/completions"
        }
        // The Azure base URL is .../openai/deployments/<deployment>. The api-version is required.
        val hasVersion = base.contains("api-version=", ignoreCase = true)
        val version = if (hasVersion) "" else "?api-version=$AZURE_API_VERSION"
        return "$base/chat/completions$version"
    }

    private fun buildPayload(config: ProviderConfig, request: ChatRequest): String {
        val messages = buildJsonArray {
            if (request.systemPrompt.isNotBlank()) {
                add(
                    buildJsonObject {
                        put("role", ChatMessage.ROLE_SYSTEM)
                        put("content", request.systemPrompt)
                    }
                )
            }
            request.messages.forEach { message ->
                add(
                    buildJsonObject {
                        // OpenAI-compatible endpoints accept "system", "user", and "assistant".
                        put("role", if (message.role == ChatMessage.ROLE_SYSTEM) ChatMessage.ROLE_USER else message.role)
                        put("content", message.content)
                    }
                )
            }
            if (request.systemPrompt.isBlank() && request.messages.isEmpty()) {
                add(
                    buildJsonObject {
                        put("role", ChatMessage.ROLE_USER)
                        put("content", "Hello")
                    }
                )
            }
        }
        return buildJsonObject {
            put("model", config.model)
            put("messages", messages)
            put("max_tokens", request.maxTokens)
            put("temperature", request.temperature)
            put("stream", false)
        }.toString()
    }

    private fun buildHeaders(config: ProviderConfig): Map<String, String> {
        val headers = mutableMapOf(
            "Content-Type" to "application/json",
            "Accept" to "application/json"
        )
        when (spec.authStyle) {
            AuthStyle.BEARER -> if (config.apiKey.isNotBlank()) {
                headers["Authorization"] = "Bearer ${config.apiKey}"
            }

            AuthStyle.HEADER -> if (config.apiKey.isNotBlank()) {
                headers[spec.authHeaderName ?: "api-key"] = config.apiKey
            }

            AuthStyle.NONE, AuthStyle.AWS_SIGV4, AuthStyle.OAUTH_BEARER -> Unit
        }
        if (spec.id == ProviderRegistry.PROVIDER_OPENROUTER) {
            headers["HTTP-Referer"] = "https://ultron.local"
            headers["X-Title"] = "Ultron"
        }
        return headers
    }

    private fun parseReply(raw: String): String {
        val root = runCatching { providerJson.parseToJsonElement(raw).jsonObject }.getOrElse {
            throw ProviderException("${spec.displayName} sent a response that is not JSON: ${raw.take(240)}")
        }
        val error = root["error"]
        if (error != null && root["choices"] == null) {
            val message = (error as? JsonObject)?.get("message").textOrNull() ?: error.textOrNull() ?: error.toString()
            throw ProviderException(message)
        }
        val choices = root["choices"] as? JsonArray
            ?: throw ProviderException("${spec.displayName} sent no choices. Response: ${raw.take(240)}")
        val first = choices.firstOrNull() as? JsonObject
            ?: throw ProviderException("${spec.displayName} returned an empty choice list.")
        val message = first["message"] as? JsonObject
        val content = message?.get("content")
        val fromContent = when (content) {
            is JsonPrimitive -> content.contentOrNull.orEmpty()
            is JsonArray -> content.joinToString("") { part ->
                (part as? JsonObject)?.get("text").textOrNull() ?: part.textOrNull().orEmpty()
            }

            else -> ""
        }
        val text = fromContent.ifBlank { first["text"].textOrNull().orEmpty() }.trim()
        if (text.isBlank()) {
            val finishReason = first["finish_reason"].textOrNull()
            val suffix = if (finishReason != null) " (finish reason: $finishReason)" else ""
            throw ProviderException("${spec.displayName} returned an empty answer$suffix.")
        }
        return text
    }

    companion object {
        private const val AZURE_API_VERSION = "2024-10-21"
    }
}
