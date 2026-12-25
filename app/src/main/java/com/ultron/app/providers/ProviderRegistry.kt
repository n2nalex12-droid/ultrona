package com.ultron.app.providers

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** How the API key (or token) is sent to the provider. */
enum class AuthStyle {
    /** Authorization: Bearer <key> */
    BEARER,

    /** A custom header named by [ProviderSpec.authHeaderName], for example x-api-key or api-key. */
    HEADER,

    /** No key is needed (local servers such as Ollama). */
    NONE,

    /** AWS Signature Version 4. The key field holds ACCESS_KEY_ID:SECRET_ACCESS_KEY[:SESSION_TOKEN]. */
    AWS_SIGV4,

    /** OAuth 2.0 access token in Authorization: Bearer. Used by Google Vertex AI. */
    OAUTH_BEARER
}

/** The wire format of the provider API. */
enum class ProviderProtocol {
    OPENAI,
    AZURE,
    ANTHROPIC,
    GEMINI,
    COHERE,
    BEDROCK,
    VERTEX,
    REPLICATE
}

/**
 * Static description of one provider.
 *
 * @property id Stable key used in preferences. Never change it after release.
 * @property displayName Name shown in the provider picker.
 * @property baseUrl Default API base URL. Some providers contain YOUR_... placeholders.
 * @property authStyle How the credential is sent.
 * @property defaultModel Suggested starter model. The user can change it in Settings.
 * @property openAiCompatible True when the provider uses OpenAI-style /chat/completions.
 * @property protocol Wire format used to pick the adapter.
 * @property authHeaderName Header name for [AuthStyle.HEADER] providers.
 * @property requiresApiKey False for local servers that work without a key.
 * @property exampleModels Suggestions shown as chips in Settings.
 * @property keyLabel Label for the credential field.
 * @property keyHint Hint shown when the credential field is empty.
 * @property setupHint Extra setup note shown under the Base URL field.
 */
data class ProviderSpec(
    val id: String,
    val displayName: String,
    val baseUrl: String,
    val authStyle: AuthStyle,
    val defaultModel: String,
    val openAiCompatible: Boolean,
    val protocol: ProviderProtocol,
    val authHeaderName: String? = null,
    val requiresApiKey: Boolean = true,
    val exampleModels: List<String> = emptyList(),
    val keyLabel: String = "API key",
    val keyHint: String = "",
    val setupHint: String = ""
)

/**
 * Registry of 36 AI providers plus the factory that builds the right [ChatProvider].
 *
 * Most providers use [OpenAiCompatibleProvider]. Anthropic, Gemini, Vertex AI, Cohere,
 * Amazon Bedrock, and Replicate use native adapters in this package.
 */
object ProviderRegistry {

    const val PROVIDER_OPENROUTER = "openrouter"
    const val DEFAULT_PROVIDER_ID = "openai"

    val all: List<ProviderSpec> = listOf(
        ProviderSpec(
            id = "openai",
            displayName = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "gpt-4o-mini",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "o4-mini"),
            keyHint = "Paste an OpenAI API key (sk-...)."
        ),
        ProviderSpec(
            id = "anthropic",
            displayName = "Anthropic",
            baseUrl = "https://api.anthropic.com/v1",
            authStyle = AuthStyle.HEADER,
            defaultModel = "claude-sonnet-4-20250514",
            openAiCompatible = false,
            protocol = ProviderProtocol.ANTHROPIC,
            authHeaderName = "x-api-key",
            exampleModels = listOf("claude-sonnet-4-20250514", "claude-3-5-haiku-latest", "claude-3-7-sonnet-latest"),
            keyHint = "Paste an Anthropic API key (sk-ant-...)."
        ),
        ProviderSpec(
            id = "gemini",
            displayName = "Google Gemini",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            authStyle = AuthStyle.HEADER,
            defaultModel = "gemini-2.5-flash",
            openAiCompatible = false,
            protocol = ProviderProtocol.GEMINI,
            authHeaderName = "x-goog-api-key",
            exampleModels = listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"),
            keyHint = "Paste a Google AI Studio API key (AIza...)."
        ),
        ProviderSpec(
            id = "groq",
            displayName = "Groq",
            baseUrl = "https://api.groq.com/openai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "llama-3.3-70b-versatile",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "openai/gpt-oss-120b"),
            keyHint = "Paste a Groq API key (gsk_...)."
        ),
        ProviderSpec(
            id = "mistral",
            displayName = "Mistral AI",
            baseUrl = "https://api.mistral.ai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "mistral-small-latest",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("mistral-small-latest", "mistral-large-latest", "open-mistral-nemo"),
            keyHint = "Paste a Mistral API key."
        ),
        ProviderSpec(
            id = "deepseek",
            displayName = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "deepseek-chat",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("deepseek-chat", "deepseek-reasoner"),
            keyHint = "Paste a DeepSeek API key."
        ),
        ProviderSpec(
            id = "xai",
            displayName = "xAI",
            baseUrl = "https://api.x.ai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "grok-3-mini",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("grok-3-mini", "grok-4", "grok-2-latest"),
            keyHint = "Paste an xAI API key (xai-...)."
        ),
        ProviderSpec(
            id = PROVIDER_OPENROUTER,
            displayName = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "openai/gpt-4o-mini",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("openai/gpt-4o-mini", "anthropic/claude-3.5-haiku", "google/gemini-2.5-flash"),
            keyHint = "Paste an OpenRouter API key (sk-or-...)."
        ),
        ProviderSpec(
            id = "together",
            displayName = "Together AI",
            baseUrl = "https://api.together.xyz/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf(
                "meta-llama/Llama-3.3-70B-Instruct-Turbo",
                "meta-llama/Meta-Llama-3.1-8B-Instruct-Turbo",
                "Qwen/Qwen2.5-72B-Instruct-Turbo"
            ),
            keyHint = "Paste a Together AI API key."
        ),
        ProviderSpec(
            id = "fireworks",
            displayName = "Fireworks",
            baseUrl = "https://api.fireworks.ai/inference/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "accounts/fireworks/models/llama-v3p3-70b-instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf(
                "accounts/fireworks/models/llama-v3p3-70b-instruct",
                "accounts/fireworks/models/llama-v3p1-8b-instruct"
            ),
            keyHint = "Paste a Fireworks API key."
        ),
        ProviderSpec(
            id = "perplexity",
            displayName = "Perplexity",
            baseUrl = "https://api.perplexity.ai",
            authStyle = AuthStyle.BEARER,
            defaultModel = "sonar",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("sonar", "sonar-pro"),
            keyHint = "Paste a Perplexity API key (pplx-...)."
        ),
        ProviderSpec(
            id = "cohere",
            displayName = "Cohere",
            baseUrl = "https://api.cohere.com/v2",
            authStyle = AuthStyle.BEARER,
            defaultModel = "command-a-03-2025",
            openAiCompatible = false,
            protocol = ProviderProtocol.COHERE,
            exampleModels = listOf("command-a-03-2025", "command-r-plus-08-2024"),
            keyHint = "Paste a Cohere API key."
        ),
        ProviderSpec(
            id = "cerebras",
            displayName = "Cerebras",
            baseUrl = "https://api.cerebras.ai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "llama-3.3-70b",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("llama-3.3-70b", "llama3.1-8b", "qwen-3-32b"),
            keyHint = "Paste a Cerebras API key (csk-...)."
        ),
        ProviderSpec(
            id = "sambanova",
            displayName = "SambaNova",
            baseUrl = "https://api.sambanova.ai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "Meta-Llama-3.3-70B-Instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("Meta-Llama-3.3-70B-Instruct", "Meta-Llama-3.1-8B-Instruct"),
            keyHint = "Paste a SambaNova API key."
        ),
        ProviderSpec(
            id = "nebius",
            displayName = "Nebius",
            baseUrl = "https://api.studio.nebius.ai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "meta-llama/Meta-Llama-3.1-70B-Instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("meta-llama/Meta-Llama-3.1-70B-Instruct", "Qwen/Qwen2.5-72B-Instruct"),
            keyHint = "Paste a Nebius AI Studio API key."
        ),
        ProviderSpec(
            id = "hyperbolic",
            displayName = "Hyperbolic",
            baseUrl = "https://api.hyperbolic.xyz/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "meta-llama/Meta-Llama-3.1-70B-Instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("meta-llama/Meta-Llama-3.1-70B-Instruct", "Qwen/Qwen2.5-72B-Instruct"),
            keyHint = "Paste a Hyperbolic API key."
        ),
        ProviderSpec(
            id = "deepinfra",
            displayName = "DeepInfra",
            baseUrl = "https://api.deepinfra.com/v1/openai",
            authStyle = AuthStyle.BEARER,
            defaultModel = "meta-llama/Meta-Llama-3.1-70B-Instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf(
                "meta-llama/Meta-Llama-3.1-70B-Instruct",
                "meta-llama/Llama-3.3-70B-Instruct-Turbo",
                "deepseek-ai/DeepSeek-V3"
            ),
            keyHint = "Paste a DeepInfra API key."
        ),
        ProviderSpec(
            id = "novita",
            displayName = "Novita AI",
            baseUrl = "https://api.novita.ai/v3/openai",
            authStyle = AuthStyle.BEARER,
            defaultModel = "meta-llama/llama-3.1-70b-instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("meta-llama/llama-3.1-70b-instruct", "meta-llama/llama-3.1-8b-instruct"),
            keyHint = "Paste a Novita API key."
        ),
        ProviderSpec(
            id = "replicate",
            displayName = "Replicate",
            baseUrl = "https://api.replicate.com/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "meta/meta-llama-3-70b-instruct",
            openAiCompatible = false,
            protocol = ProviderProtocol.REPLICATE,
            exampleModels = listOf("meta/meta-llama-3-70b-instruct", "meta/meta-llama-3-8b-instruct"),
            keyLabel = "Replicate API token",
            keyHint = "Paste a Replicate API token (r8_...).",
            setupHint = "The model name must be owner/name of a Replicate text model. The app calls /v1/models/{owner}/{name}/predictions and waits for the output."
        ),
        ProviderSpec(
            id = "huggingface",
            displayName = "Hugging Face",
            baseUrl = "https://router.huggingface.co/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "meta-llama/Llama-3.3-70B-Instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf(
                "meta-llama/Llama-3.3-70B-Instruct",
                "Qwen/Qwen2.5-72B-Instruct",
                "mistralai/Mistral-7B-Instruct-v0.3"
            ),
            keyLabel = "Hugging Face token",
            keyHint = "Paste a Hugging Face access token (hf_...).",
            setupHint = "Uses the Hugging Face Inference Providers router. Your token needs permission to call Inference Providers."
        ),
        ProviderSpec(
            id = "ollama",
            displayName = "Ollama (local)",
            baseUrl = "http://10.0.2.2:11434/v1",
            authStyle = AuthStyle.NONE,
            defaultModel = "llama3.2",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            requiresApiKey = false,
            exampleModels = listOf("llama3.2", "qwen2.5", "mistral"),
            keyLabel = "API key (optional)",
            keyHint = "Not needed for local Ollama. Leave blank.",
            setupHint = "10.0.2.2 reaches your computer from the Android emulator. On a real phone, replace it with your computer's LAN IP, for example http://192.168.1.20:11434/v1. Plain HTTP is allowed by this app for local servers."
        ),
        ProviderSpec(
            id = "lmstudio",
            displayName = "LM Studio (local)",
            baseUrl = "http://10.0.2.2:1234/v1",
            authStyle = AuthStyle.NONE,
            defaultModel = "local-model",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            requiresApiKey = false,
            exampleModels = listOf("local-model"),
            keyLabel = "API key (optional)",
            keyHint = "Not needed for local LM Studio. Leave blank.",
            setupHint = "Start the local server in LM Studio. 10.0.2.2 reaches your computer from the emulator. On a real phone, use your computer's LAN IP with port 1234. Any model name works because LM Studio serves the loaded model."
        ),
        ProviderSpec(
            id = "azure",
            displayName = "Azure OpenAI",
            baseUrl = "https://YOUR-RESOURCE.openai.azure.com/openai/deployments/YOUR-DEPLOYMENT",
            authStyle = AuthStyle.HEADER,
            defaultModel = "gpt-4o-mini",
            openAiCompatible = true,
            protocol = ProviderProtocol.AZURE,
            authHeaderName = "api-key",
            exampleModels = listOf("gpt-4o-mini", "gpt-4o"),
            keyLabel = "Azure API key",
            keyHint = "Paste the key from your Azure OpenAI resource.",
            setupHint = "Replace YOUR-RESOURCE and YOUR-DEPLOYMENT in Base URL. The API version (2024-10-21) is added for you. Azure ignores the model name and uses the deployment in the URL."
        ),
        ProviderSpec(
            id = "bedrock",
            displayName = "Amazon Bedrock",
            baseUrl = "https://bedrock-runtime.us-east-1.amazonaws.com",
            authStyle = AuthStyle.AWS_SIGV4,
            defaultModel = "us.anthropic.claude-3-5-haiku-20241022-v1:0",
            openAiCompatible = false,
            protocol = ProviderProtocol.BEDROCK,
            exampleModels = listOf(
                "us.anthropic.claude-3-5-haiku-20241022-v1:0",
                "us.anthropic.claude-3-5-sonnet-20241022-v2:0",
                "amazon.nova-lite-v1:0"
            ),
            keyLabel = "AWS access key ID : secret access key",
            keyHint = "Paste ACCESS_KEY_ID:SECRET_ACCESS_KEY. Add :SESSION_TOKEN at the end if you use temporary credentials.",
            setupHint = "The region is read from the Bedrock runtime URL (for example us-east-1). Enable the model in your AWS account first. Requests are signed with AWS Signature Version 4."
        ),
        ProviderSpec(
            id = "vertex",
            displayName = "Google Vertex AI",
            baseUrl = "https://us-central1-aiplatform.googleapis.com/v1/projects/YOUR_PROJECT/locations/us-central1/publishers/google/models",
            authStyle = AuthStyle.OAUTH_BEARER,
            defaultModel = "gemini-2.5-flash",
            openAiCompatible = false,
            protocol = ProviderProtocol.VERTEX,
            exampleModels = listOf("gemini-2.5-flash", "gemini-2.5-pro"),
            keyLabel = "OAuth access token",
            keyHint = "Paste a short-lived OAuth access token, for example from gcloud auth print-access-token.",
            setupHint = "Replace YOUR_PROJECT in Base URL. The token expires after about one hour, so paste a new one when requests start failing with 401."
        ),
        ProviderSpec(
            id = "ai21",
            displayName = "AI21 Labs",
            baseUrl = "https://api.ai21.com/studio/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "jamba-1.5-mini",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("jamba-1.5-mini", "jamba-1.5-large"),
            keyHint = "Paste an AI21 API key."
        ),
        ProviderSpec(
            id = "writer",
            displayName = "Writer",
            baseUrl = "https://api.writer.com/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "palmyra-x5",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("palmyra-x5", "palmyra-x-004"),
            keyHint = "Paste a Writer API key."
        ),
        ProviderSpec(
            id = "upstage",
            displayName = "Upstage",
            baseUrl = "https://api.upstage.ai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "solar-pro2",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("solar-pro2", "solar-mini"),
            keyHint = "Paste an Upstage API key (up-...)."
        ),
        ProviderSpec(
            id = "zhipu",
            displayName = "Zhipu (GLM)",
            baseUrl = "https://open.bigmodel.cn/api/paas/v4",
            authStyle = AuthStyle.BEARER,
            defaultModel = "glm-4-flash",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("glm-4-flash", "glm-4-plus", "glm-4.5"),
            keyHint = "Paste a Zhipu AI API key."
        ),
        ProviderSpec(
            id = "moonshot",
            displayName = "Moonshot (Kimi)",
            baseUrl = "https://api.moonshot.ai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "moonshot-v1-8k",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("moonshot-v1-8k", "moonshot-v1-32k", "kimi-k2-0905-preview"),
            keyHint = "Paste a Moonshot API key (sk-...)."
        ),
        ProviderSpec(
            id = "qwen",
            displayName = "Qwen (DashScope)",
            baseUrl = "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "qwen-plus",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("qwen-plus", "qwen-max", "qwen-turbo"),
            keyHint = "Paste a DashScope API key (sk-...).",
            setupHint = "This is the international (Singapore) endpoint. For the China endpoint, choose Alibaba Cloud Model Studio instead."
        ),
        ProviderSpec(
            id = "minimax",
            displayName = "MiniMax",
            baseUrl = "https://api.minimax.io/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "MiniMax-Text-01",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("MiniMax-Text-01", "MiniMax-M2"),
            keyHint = "Paste a MiniMax API key."
        ),
        ProviderSpec(
            id = "alibaba",
            displayName = "Alibaba Cloud Model Studio",
            baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "qwen-plus",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf("qwen-plus", "qwen-max", "qwen-turbo"),
            keyHint = "Paste a DashScope (China) API key.",
            setupHint = "This is the China (Beijing) endpoint. For the international endpoint, choose Qwen (DashScope) instead."
        ),
        ProviderSpec(
            id = "nvidia",
            displayName = "NVIDIA NIM",
            baseUrl = "https://integrate.api.nvidia.com/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "meta/llama-3.3-70b-instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf(
                "meta/llama-3.3-70b-instruct",
                "nvidia/llama-3.3-nemotron-super-49b-v1",
                "deepseek-ai/deepseek-r1"
            ),
            keyHint = "Paste an NVIDIA API key (nvapi-...)."
        ),
        ProviderSpec(
            id = "github",
            displayName = "GitHub Models",
            baseUrl = "https://models.github.ai/inference",
            authStyle = AuthStyle.BEARER,
            defaultModel = "openai/gpt-4o-mini",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf(
                "openai/gpt-4o-mini",
                "openai/gpt-4.1-mini",
                "meta/Llama-3.3-70B-Instruct"
            ),
            keyLabel = "GitHub token",
            keyHint = "Paste a GitHub personal access token with the models:read permission (github_pat_... or ghp_...).",
            setupHint = "Uses GitHub Models at models.github.ai. Free and paid tiers depend on your GitHub account."
        ),
        ProviderSpec(
            id = "cloudflare",
            displayName = "Cloudflare Workers AI",
            baseUrl = "https://api.cloudflare.com/client/v4/accounts/YOUR_ACCOUNT_ID/ai/v1",
            authStyle = AuthStyle.BEARER,
            defaultModel = "@cf/meta/llama-3.1-8b-instruct",
            openAiCompatible = true,
            protocol = ProviderProtocol.OPENAI,
            exampleModels = listOf(
                "@cf/meta/llama-3.1-8b-instruct",
                "@cf/meta/llama-3.3-70b-instruct-fp8-fast"
            ),
            keyLabel = "Cloudflare API token",
            keyHint = "Paste a Cloudflare API token with Workers AI access.",
            setupHint = "Replace YOUR_ACCOUNT_ID in Base URL with your Cloudflare account ID. The OpenAI-compatible endpoint is .../ai/v1/chat/completions."
        )
    )

    private val byId: Map<String, ProviderSpec> = all.associateBy { it.id }

    fun byId(id: String): ProviderSpec = byId[id] ?: all.first()

    fun exists(id: String): Boolean = byId.containsKey(id)

    /** Builds the adapter for a provider. */
    fun createProvider(spec: ProviderSpec): ChatProvider = when (spec.protocol) {
        ProviderProtocol.OPENAI, ProviderProtocol.AZURE -> OpenAiCompatibleProvider(spec)
        ProviderProtocol.ANTHROPIC -> AnthropicProvider(spec)
        ProviderProtocol.GEMINI, ProviderProtocol.VERTEX -> GeminiProvider(spec)
        ProviderProtocol.COHERE -> CohereProvider(spec)
        ProviderProtocol.BEDROCK -> BedrockProvider(spec)
        ProviderProtocol.REPLICATE -> ReplicateProvider(spec)
    }

    fun createProvider(providerId: String): ChatProvider = createProvider(byId(providerId))
}

// =========================================================================
// Native adapters for providers that are not OpenAI-compatible.
// They live here so ProviderRegistry.kt is the single place that maps
// provider ids to adapters.
// =========================================================================

/** Cohere v2 Chat API: POST {baseUrl}/chat with Bearer auth. */
private class CohereProvider(private val spec: ProviderSpec) : ChatProvider {

    override suspend fun chat(config: ProviderConfig, request: ChatRequest): Result<String> =
        runProviderCall {
            if (config.apiKey.isBlank()) {
                throw ProviderException("No API key is saved for ${spec.displayName}. Open Settings, paste the key, and press Save.")
            }
            val base = requireBaseUrl(config)
            val url = if (base.endsWith("/chat")) base else "$base/chat"
            val messages = buildJsonArray {
                if (request.systemPrompt.isNotBlank()) {
                    add(
                        buildJsonObject {
                            put("role", ChatMessage.ROLE_SYSTEM)
                            put("content", request.systemPrompt)
                        }
                    )
                }
                request.messages
                    .filter { it.role != ChatMessage.ROLE_SYSTEM }
                    .forEach { message ->
                        add(
                            buildJsonObject {
                                put(
                                    "role",
                                    if (message.role == ChatMessage.ROLE_ASSISTANT) {
                                        ChatMessage.ROLE_ASSISTANT
                                    } else {
                                        ChatMessage.ROLE_USER
                                    }
                                )
                                put("content", message.content)
                            }
                        )
                    }
                if (request.systemPrompt.isBlank() && request.messages.none { it.role != ChatMessage.ROLE_SYSTEM }) {
                    add(
                        buildJsonObject {
                            put("role", ChatMessage.ROLE_USER)
                            put("content", "Hello")
                        }
                    )
                }
            }
            val payload = buildJsonObject {
                put("model", config.model)
                put("messages", messages)
                put("max_tokens", request.maxTokens)
                put("temperature", request.temperature)
            }.toString()
            val headers = mapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json",
                "Authorization" to "Bearer ${config.apiKey}"
            )
            val body = executeJson(url, headers, payload)
            val root = runCatching { providerJson.parseToJsonElement(body).jsonObject }.getOrElse {
                throw ProviderException("${spec.displayName} sent a response that is not JSON: ${body.take(240)}")
            }
            val error = root["error"]
            if (error != null) {
                val message = (error as? JsonObject)?.get("message").textOrNull() ?: error.textOrNull() ?: error.toString()
                throw ProviderException(message)
            }
            val message = root["message"] as? JsonObject
            val parts = message?.get("content") as? JsonArray
            val text = parts?.joinToString("") { part ->
                (part as? JsonObject)?.get("text").textOrNull().orEmpty()
            }.orEmpty().trim().ifBlank { root["text"].textOrNull().orEmpty().trim() }
            if (text.isBlank()) {
                throw ProviderException("${spec.displayName} returned an empty answer.")
            }
            text
        }
}

/**
 * Amazon Bedrock Converse API with AWS Signature Version 4.
 *
 * The key field is ACCESS_KEY_ID:SECRET_ACCESS_KEY[:SESSION_TOKEN].
 * POST {baseUrl}/model/{url-encoded model}/converse
 */
private class BedrockProvider(private val spec: ProviderSpec) : ChatProvider {

    override suspend fun chat(config: ProviderConfig, request: ChatRequest): Result<String> =
        runProviderCall {
            val parts = config.apiKey.trim().split(":", limit = 3)
            if (parts.size < 2 || parts[0].isBlank() || parts[1].isBlank()) {
                throw ProviderException(
                    "Amazon Bedrock needs AWS credentials. In Settings, paste them in the key field as " +
                        "ACCESS_KEY_ID:SECRET_ACCESS_KEY (add :SESSION_TOKEN at the end if you use one)."
                )
            }
            val accessKey = parts[0].trim()
            val secretKey = parts[1].trim()
            val sessionToken = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }

            val base = requireBaseUrl(config)
            val uri = runCatching { URI(base) }.getOrElse {
                throw ProviderException("The Bedrock base URL is not valid: $base")
            }
            val host = uri.host ?: throw ProviderException("The Bedrock base URL has no host: $base")
            val port = uri.port
            val hostHeader = if (port == -1 || port == 80 || port == 443) host else "$host:$port"
            val region = Regex("bedrock-runtime\\.([a-z0-9-]+)\\.").find(host)?.groupValues?.getOrNull(1)
                ?: "us-east-1"
            val encodedModel = URLEncoder.encode(config.model, "UTF-8").replace("+", "%20")
            val path = "/model/$encodedModel/converse"
            val endpoint = "$base$path"

            val conversation = request.messages.filter { it.role != ChatMessage.ROLE_SYSTEM }
            val messages = buildJsonArray {
                conversation.forEach { message ->
                    add(
                        buildJsonObject {
                            put(
                                "role",
                                if (message.role == ChatMessage.ROLE_ASSISTANT) "assistant" else "user"
                            )
                            put(
                                "content",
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
                                "content",
                                buildJsonArray {
                                    add(buildJsonObject { put("text", request.systemPrompt.ifBlank { "Hello" }) })
                                }
                            )
                        }
                    )
                }
            }
            val payload = buildJsonObject {
                if (request.systemPrompt.isNotBlank()) {
                    put(
                        "system",
                        buildJsonArray {
                            add(buildJsonObject { put("text", request.systemPrompt) })
                        }
                    )
                }
                put("messages", messages)
                put(
                    "inferenceConfig",
                    buildJsonObject {
                        put("maxTokens", request.maxTokens)
                        put("temperature", request.temperature.coerceIn(0.0, 1.0))
                    }
                )
            }.toString()

            val dateTime = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
                .withZone(ZoneOffset.UTC)
                .format(Instant.now())
            val date = dateTime.substring(0, 8)
            val payloadHash = sha256Hex(payload)

            // Sorted lowercase header names are required for the canonical request.
            val signedHeadersMap = sortedMapOf(
                "content-type" to "application/json",
                "host" to hostHeader,
                "x-amz-content-sha256" to payloadHash,
                "x-amz-date" to dateTime
            )
            sessionToken?.let { signedHeadersMap["x-amz-security-token"] = it }
            val canonicalHeaders = signedHeadersMap.entries.joinToString("") { "${it.key}:${it.value}\n" }
            val signedHeaders = signedHeadersMap.keys.joinToString(";")
            val canonicalRequest = "POST\n$path\n\n$canonicalHeaders\n$signedHeaders\n$payloadHash"
            val scope = "$date/$region/bedrock/aws4_request"
            val stringToSign = "AWS4-HMAC-SHA256\n$dateTime\n$scope\n${sha256Hex(canonicalRequest)}"
            val signingKey = hmacSha256(
                hmacSha256(
                    hmacSha256(
                        hmacSha256(("AWS4$secretKey").toByteArray(Charsets.UTF_8), date),
                        region
                    ),
                    "bedrock"
                ),
                "aws4_request"
            )
            val signature = hex(hmacSha256(signingKey, stringToSign))
            val authorization = "AWS4-HMAC-SHA256 Credential=$accessKey/$scope, " +
                "SignedHeaders=$signedHeaders, Signature=$signature"

            val headers = mutableMapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json",
                "X-Amz-Date" to dateTime,
                "X-Amz-Content-Sha256" to payloadHash,
                "Authorization" to authorization
            )
            sessionToken?.let { headers["X-Amz-Security-Token"] = it }

            val body = executeJson(endpoint, headers, payload)
            val root = runCatching { providerJson.parseToJsonElement(body).jsonObject }.getOrElse {
                throw ProviderException("${spec.displayName} sent a response that is not JSON: ${body.take(240)}")
            }
            val output = root["output"] as? JsonObject
            val content = (output?.get("message") as? JsonObject)?.get("content") as? JsonArray
            val text = content?.joinToString("") { block ->
                (block as? JsonObject)?.get("text").textOrNull().orEmpty()
            }.orEmpty().trim()
            if (text.isNotBlank()) return@runProviderCall text
            val message = root["message"].textOrNull() ?: root["Message"].textOrNull()
            throw ProviderException(message ?: "Amazon Bedrock returned no text: ${body.take(240)}")
        }
}

/**
 * Replicate predictions API for text models.
 * POST {baseUrl}/models/{owner}/{name}/predictions with Prefer: wait.
 */
private class ReplicateProvider(private val spec: ProviderSpec) : ChatProvider {

    override suspend fun chat(config: ProviderConfig, request: ChatRequest): Result<String> =
        runProviderCall {
            if (config.apiKey.isBlank()) {
                throw ProviderException("No API token is saved for ${spec.displayName}. Open Settings, paste the token, and press Save.")
            }
            val base = requireBaseUrl(config)
            val model = config.model.trim().trimStart('/')
            if (!model.contains("/")) {
                throw ProviderException("Replicate model names look like owner/name, for example meta/meta-llama-3-70b-instruct.")
            }
            val url = "$base/models/$model/predictions"
            val transcript = buildString {
                request.messages
                    .filter { it.role != ChatMessage.ROLE_SYSTEM }
                    .forEach { message ->
                        val speaker = if (message.role == ChatMessage.ROLE_ASSISTANT) "Assistant" else "User"
                        append(speaker)
                        append(": ")
                        appendLine(message.content)
                    }
                append("Assistant:")
            }
            val payload = buildJsonObject {
                put(
                    "input",
                    buildJsonObject {
                        put("prompt", transcript)
                        if (request.systemPrompt.isNotBlank()) put("system_prompt", request.systemPrompt)
                        put("max_new_tokens", request.maxTokens)
                        put("temperature", request.temperature)
                    }
                )
            }.toString()
            val headers = mapOf(
                "Content-Type" to "application/json",
                "Accept" to "application/json",
                "Authorization" to "Bearer ${config.apiKey}",
                "Prefer" to "wait"
            )
            val body = executeJson(url, headers, payload)
            val root = runCatching { providerJson.parseToJsonElement(body).jsonObject }.getOrElse {
                throw ProviderException("${spec.displayName} sent a response that is not JSON: ${body.take(240)}")
            }
            val status = root["status"].textOrNull()
            val text = replicateOutputText(root["output"]).trim()
            if (text.isNotBlank()) return@runProviderCall text
            val error = root["error"]
            val errorText = error.textOrNull()
                ?: (error as? JsonObject)?.get("message").textOrNull()
                ?: error?.toString()
            throw ProviderException(
                errorText ?: "Replicate returned no output (status: ${status ?: "unknown"}). Try again in a moment."
            )
        }

    private fun replicateOutputText(element: kotlinx.serialization.json.JsonElement?): String = when (element) {
        is JsonPrimitive -> element.contentOrNull.orEmpty()
        is JsonArray -> element.joinToString("") { replicateOutputText(it) }
        is JsonObject -> (element["text"] ?: element["output"] ?: element["content"])
            ?.let { replicateOutputText(it) }
            ?: ""

        else -> ""
    }
}

// -------------------------------------------------------------------------
// SigV4 helpers for Amazon Bedrock
// -------------------------------------------------------------------------

private fun sha256Hex(value: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    return hex(digest)
}

private fun hmacSha256(key: ByteArray, value: String): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    return mac.doFinal(value.toByteArray(Charsets.UTF_8))
}

private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
