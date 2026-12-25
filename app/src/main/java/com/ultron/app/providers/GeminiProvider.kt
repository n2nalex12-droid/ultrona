package com.ultron.app.providers

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Native adapter for two Google APIs that share the generateContent body format:
 *
 *  - Google Gemini (AI Studio key): POST {baseUrl}/models/{model}:generateContent
 *    with the key in the x-goog-api-key header.
 *  - Google Vertex AI (OAuth access token): POST {baseUrl}/{model}:generateContent
 *    where baseUrl already ends with /models, and the token goes in Authorization: Bearer.
 */
class GeminiProvider(private val spec: ProviderSpec) : ChatProvider {

    override suspend fun chat(config: ProviderConfig, request: ChatRequest): Result<String> =
        runProviderCall {
            if (spec.requiresApiKey && config.apiKey.isBlank()) {
                throw ProviderException(
                    "No ${spec.keyLabel.lowercase()} is saved for ${spec.displayName}. " +
                        "Open Settings, add it, and press Save."
                )
            }
            val base = requireBaseUrl(config)
            val model = config.model.removePrefix("models/").trim()
            if (model.isBlank()) {
                throw ProviderException("No model name is set for ${spec.displayName}. Add one in Settings.")
            }
            val url = if (spec.protocol == ProviderProtocol.VERTEX) {
                "$base/$model:generateContent"
            } else {
                "$base/models/$model:generateContent"
            }
            val payload = buildPayload(request)
            val headers = mutableMapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json"
            )
            if (spec.protocol == ProviderProtocol.VERTEX) {
                headers["Authorization"] = "Bearer ${config.apiKey}"
            } else {
                headers["x-goog-api-key"] = config.apiKey
            }
            val body = executeJson(url, headers, payload)
            parseReply(body)
        }

    private fun buildPayload(request: ChatRequest): String {
        // Gemini uses "model" for assistant turns. Vertex AI accepts the same role name.
        val conversation = request.messages.filter { it.role != ChatMessage.ROLE_SYSTEM }
        val contents = buildJsonArray {
            conversation.forEach { message ->
                add(
                    buildJsonObject {
                        put("role", if (message.role == ChatMessage.ROLE_ASSISTANT) "model" else "user")
                        put(
                            "parts",
                            buildJsonArray {
                                add(buildJsonObject { put("text", message.content) })
                            }
                        )
                    }
                )
            }
            if (conversation.isEmpty()) {
                add(
                    buildJsonObject {
                        put("role", "user")
                        put(
                            "parts",
                            buildJsonArray {
                                add(buildJsonObject { put("text", request.systemPrompt.ifBlank { "Hello" }) })
                            }
                        )
                    }
                )
            }
        }
        return buildJsonObject {
            if (request.systemPrompt.isNotBlank()) {
                put(
                    "systemInstruction",
                    buildJsonObject {
                        put(
                            "parts",
                            buildJsonArray {
                                add(buildJsonObject { put("text", request.systemPrompt) })
                            }
                        )
                    }
                )
            }
            put("contents", contents)
            put(
                "generationConfig",
                buildJsonObject {
                    put("temperature", request.temperature)
                    put("maxOutputTokens", request.maxTokens)
                }
            )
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
        val candidates = root["candidates"] as? JsonArray
        val first = candidates?.firstOrNull() as? JsonObject
        if (first == null) {
            val blockReason = ((root["promptFeedback"] as? JsonObject)?.get("blockReason")).textOrNull()
            if (blockReason != null) {
                throw ProviderException("${spec.displayName} blocked this request ($blockReason).")
            }
            throw ProviderException("${spec.displayName} returned no candidates. Response: ${raw.take(240)}")
        }
        val parts = (first["content"] as? JsonObject)?.get("parts") as? JsonArray
        val text = parts?.joinToString("") { part ->
            (part as? JsonObject)?.get("text").textOrNull().orEmpty()
        }.orEmpty().trim()
        if (text.isBlank()) {
            val finishReason = first["finishReason"].textOrNull()
            val suffix = if (finishReason != null) " (finish reason: $finishReason)" else ""
            throw ProviderException("${spec.displayName} returned an empty answer$suffix.")
        }
        return text
    }
}
