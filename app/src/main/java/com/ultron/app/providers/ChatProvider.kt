package com.ultron.app.providers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * One common interface for every AI provider.
 *
 * Implementations return Result.success(replyText) or Result.failure(exception with a user-readable
 * message). They must not log the config or the API key.
 */
interface ChatProvider {
    suspend fun chat(config: ProviderConfig, request: ChatRequest): Result<String>
}

/** Runs a provider call. Cancellation is rethrown so the Stop button stops network calls. */
suspend fun <T> runProviderCall(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (t: Throwable) {
    Result.failure(t)
}

/** A failure with a message that can be shown to the user. */
class ProviderException(message: String) : Exception(message)

internal val providerJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

/** Shared HTTP client. Timeouts are generous because some local models answer slowly. */
internal val ultronHttpClient: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(150, TimeUnit.SECONDS)
        .build()
}

/** Non-blocking execute for OkHttp. Cancelling the coroutine cancels the HTTP call. */
internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation {
        runCatching { cancel() }
    }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            if (continuation.isActive) {
                continuation.resume(response)
            } else {
                response.close()
            }
        }
    })
}

internal fun jsonPostRequest(url: String, headers: Map<String, String>, payload: String): Request {
    val builder = Request.Builder()
        .url(url)
        .post(payload.toRequestBody(JSON_MEDIA_TYPE))
    headers.forEach { (name, value) -> builder.header(name, value) }
    return builder.build()
}

/** Sends a JSON POST and returns the response body. Throws [ProviderException] on HTTP errors. */
internal suspend fun executeJson(url: String, headers: Map<String, String>, payload: String): String {
    val request = jsonPostRequest(url, headers, payload)
    ultronHttpClient.newCall(request).awaitResponse().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            throw ProviderException(formatHttpError(response.code, body))
        }
        return body
    }
}

/** Turns an error response body into a short message. */
internal fun formatHttpError(code: Int, body: String): String {
    val parsed = runCatching {
        val root = providerJson.parseToJsonElement(body)
        val obj = root as? JsonObject
        val error = obj?.get("error")
        when (error) {
            is JsonObject -> error["message"].textOrNull() ?: error["type"].textOrNull() ?: error.toString()
            is JsonPrimitive -> error.contentOrNull
            else -> obj?.get("message").textOrNull() ?: obj?.get("detail").textOrNull()
        }
    }.getOrNull()
    val detail = parsed?.takeIf { it.isNotBlank() } ?: body.trim().take(300)
    return if (detail.isBlank()) "HTTP $code (empty response body)" else "HTTP $code: $detail"
}

/** Safe text access for JSON values. Returns null for objects, arrays, and JSON null. */
internal fun JsonElement?.textOrNull(): String? = (this as? JsonPrimitive)?.contentOrNull

/**
 * Returns a clean base URL or throws a helpful error.
 * The YOUR_... check catches the placeholder URLs in the registry before any network call.
 */
internal fun requireBaseUrl(config: ProviderConfig): String {
    val base = config.baseUrl.trim().trimEnd('/')
    if (base.isBlank()) {
        throw ProviderException("No base URL is set. Open Settings and add a base URL for this provider.")
    }
    if (!base.startsWith("http://") && !base.startsWith("https://")) {
        throw ProviderException("The base URL must start with http:// or https://. Current value: $base")
    }
    if (base.contains("YOUR_")) {
        throw ProviderException("Replace the YOUR_... placeholder in the Base URL override in Settings.")
    }
    return base
}
