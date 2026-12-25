package com.ultron.app.agent

import android.content.Context
import com.ultron.app.data.SettingsRepository
import com.ultron.app.providers.ChatMessage
import com.ultron.app.providers.ChatRequest
import com.ultron.app.providers.ProviderRegistry
import com.ultron.app.screen.UltronAccessibilityService
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The visible state of one Ultron run. */
sealed class AgentState {
    data object Idle : AgentState()
    data object Thinking : AgentState()
    data class Acting(val description: String) : AgentState()
    data class WaitingConfirm(val action: Action, val reason: String) : AgentState()
    data class Spoken(val message: String) : AgentState()
    data class Finished(val message: String) : AgentState()
    data class Failed(val message: String) : AgentState()
}

/**
 * Runs the read screen -> ask AI -> run action loop.
 *
 * The loop stops on reply, confirm_needed, done, a failure, or after [MAX_STEPS] steps.
 * A confirmation can be continued with [resumeAfterConfirm] using the saved [history].
 */
class AgentLoop(
    private val context: Context,
    private val settings: SettingsRepository
) {
    private val executor = ActionExecutor(context)

    private val _state = MutableStateFlow<AgentState>(AgentState.Idle)
    val state: StateFlow<AgentState> = _state.asStateFlow()

    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    /** Starts a new run with an empty history. */
    suspend fun run(goal: String) {
        _history.value = emptyList()
        runLoop(goal, startStep = 1)
    }

    /**
     * Continues a run after the user confirmed a confirm_needed action.
     * The saved history is restored and the step count continues where it stopped.
     */
    suspend fun resumeAfterConfirm(goal: String, history: List<String>) {
        _history.value = history.toList()
        runLoop(goal, startStep = _history.value.size + 1)
    }

    private suspend fun runLoop(goal: String, startStep: Int) {
        try {
            val spec = ProviderRegistry.byId(settings.settings.value.providerId)
            val config = settings.resolvedConfig(spec.id)

            if (spec.requiresApiKey && config.apiKey.isBlank()) {
                _state.value = AgentState.Failed("Add an API key in Settings")
                return
            }
            val provider = ProviderRegistry.createProvider(spec)

            for (step in startStep..MAX_STEPS) {
                _state.value = AgentState.Thinking

                // Read the current screen. Service off or a missing window gives an empty list.
                val screen = runCatching {
                    UltronAccessibilityService.get()?.screenText()
                }.getOrNull().orEmpty()

                val userContent = buildString {
                    append(buildDecisionPrompt(goal, step, MAX_STEPS))
                    append("\n\n")
                    append(buildUserMessage(goal, screen, _history.value))
                }

                val firstRequest = ChatRequest(
                    model = config.model,
                    systemPrompt = SYSTEM_PROMPT,
                    messages = listOf(ChatMessage.user(userContent)),
                    maxTokens = MAX_TOKENS,
                    temperature = 0.2
                )
                val firstResult = provider.chat(config, firstRequest)
                if (firstResult.isFailure) {
                    _state.value = AgentState.Failed(failureMessage(firstResult.exceptionOrNull()))
                    return
                }

                val raw = firstResult.getOrNull().orEmpty()
                var action = ActionParser.parse(raw)

                // One retry: tell the model what went wrong and ask for JSON only.
                if (action == null) {
                    val correction = buildString {
                        append("Your last reply was not a valid action. ")
                        append("Reply with one JSON object only. ")
                        append("Allowed actions: ")
                        append(ActionParser.allowed.joinToString(", "))
                        append(". ")
                        append("Schema: {\"action\":\"...\", \"target\":0, \"text\":\"...\", ")
                        append("\"x\":0, \"y\":0, \"appName\":\"...\", \"url\":\"...\", \"reason\":\"...\"}.")
                    }
                    val retryMessages = listOf(
                        ChatMessage.user(userContent),
                        ChatMessage.assistant(raw),
                        ChatMessage.user(correction)
                    )
                    val retryRequest = ChatRequest(
                        model = config.model,
                        systemPrompt = SYSTEM_PROMPT,
                        messages = retryMessages,
                        maxTokens = MAX_TOKENS,
                        temperature = 0.1
                    )
                    val retryResult = provider.chat(config, retryRequest)
                    if (retryResult.isFailure) {
                        _state.value = AgentState.Failed(failureMessage(retryResult.exceptionOrNull()))
                        return
                    }
                    action = ActionParser.parse(retryResult.getOrNull().orEmpty())
                    if (action == null) {
                        _state.value = AgentState.Failed("The AI did not reply with a valid JSON action.")
                        return
                    }
                }

                _state.value = AgentState.Acting(describeAction(action))
                val result = executor.execute(action)

                // History line: step number, action, first 80 characters of the result.
                val historyLine = "Step $step: ${actionLabel(action)} -> ${oneLine(result.message).take(80)}"
                _history.value = _history.value + historyLine

                when {
                    result.needsConfirm -> {
                        _state.value = AgentState.WaitingConfirm(action, result.message)
                        return
                    }

                    result.finished -> {
                        _state.value = AgentState.Finished(result.message)
                        return
                    }

                    action.action == "reply" -> {
                        _state.value = AgentState.Spoken(result.message)
                        return
                    }
                }

                delay(STEP_DELAY_MS)
            }

            _state.value = AgentState.Failed("Reached the maximum of $MAX_STEPS steps without finishing.")
        } catch (t: Throwable) {
            _state.value = AgentState.Failed(
                t.message?.takeIf { it.isNotBlank() } ?: "Unknown error"
            )
        }
    }

    private fun describeAction(action: Action): String = when (action.action) {
        "tap" -> "Tapping ${action.target?.let { "element $it" } ?: "the screen"}"
        "long_press" -> "Long-pressing ${action.target?.let { "element $it" } ?: "the screen"}"
        "type_text" -> "Typing text${action.target?.let { " into element $it" } ?: ""}"
        "scroll" -> "Scrolling ${action.text?.takeIf { it.isNotBlank() } ?: "down"}"
        "swipe" -> "Swiping${action.text?.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""}"
        "back" -> "Pressing Back"
        "home" -> "Pressing Home"
        "open_app" -> "Opening ${action.appName?.takeIf { it.isNotBlank() } ?: "an app"}"
        "open_url" -> "Opening ${action.url?.takeIf { it.isNotBlank() } ?: "a URL"}"
        "read_screen" -> "Reading the screen"
        "wait" -> "Waiting"
        "reply" -> "Replying to you"
        "confirm_needed" -> "Asking for confirmation"
        "done" -> "Finishing"
        else -> action.action
    }

    /** Compact action label for a history line, for example "tap #3". */
    private fun actionLabel(action: Action): String = buildString {
        append(action.action)
        action.target?.let { append(" #").append(it) }
        when (action.action) {
            "type_text" -> action.text?.takeIf { it.isNotBlank() }?.let {
                append(" \"").append(oneLine(it).take(40)).append("\"")
            }

            "scroll", "swipe" -> action.text?.takeIf { it.isNotBlank() }?.let {
                append(" ").append(oneLine(it).take(20))
            }

            "open_app" -> action.appName?.takeIf { it.isNotBlank() }?.let {
                append(" ").append(oneLine(it).take(40))
            }

            "open_url" -> action.url?.takeIf { it.isNotBlank() }?.let {
                append(" ").append(oneLine(it).take(60))
            }
        }
    }

    private fun oneLine(text: String): String = text.replace(WHITESPACE, " ").trim()

    private fun failureMessage(error: Throwable?): String {
        return error?.message?.takeIf { it.isNotBlank() } ?: "The AI request failed"
    }

    companion object {
        const val MAX_STEPS = 15
        private const val MAX_TOKENS = 600
        private const val STEP_DELAY_MS = 600L
        private val WHITESPACE = Regex("\\s+")
    }
}
