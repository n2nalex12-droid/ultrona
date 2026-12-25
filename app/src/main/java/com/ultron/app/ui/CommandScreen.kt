package com.ultron.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultron.app.agent.AgentLoop
import com.ultron.app.agent.AgentState
import com.ultron.app.data.SettingsRepository
import com.ultron.app.screen.UltronAccessibilityService
import com.ultron.app.ui.theme.UltronAmber
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Main screen: command bar, step history, current agent state, and the confirmation dialog.
 *
 * Speech input uses the system RecognizerIntent, so no speech library is needed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommandScreen(
    loop: AgentLoop,
    settings: SettingsRepository,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by loop.state.collectAsStateWithLifecycle()
    val history by loop.history.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val listState = rememberLazyListState()

    var command by rememberSaveable { mutableStateOf("") }
    var activeGoal by rememberSaveable { mutableStateOf("") }
    var accessibilityOn by remember { mutableStateOf(UltronAccessibilityService.isRunning()) }
    var runJob by remember { mutableStateOf<Job?>(null) }
    var stoppedByUser by remember { mutableStateOf(false) }
    var confirmDismissed by remember { mutableStateOf(false) }

    val running = state is AgentState.Thinking || state is AgentState.Acting

    // Check the accessibility service again when the user comes back from system settings.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityOn = UltronAccessibilityService.isRunning()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Show the dialog again whenever the loop enters a new WaitingConfirm state.
    LaunchedEffect(state) {
        if (state is AgentState.WaitingConfirm) {
            confirmDismissed = false
        }
    }

    // Keep the newest step visible.
    LaunchedEffect(history.size) {
        if (history.isNotEmpty()) {
            listState.animateScrollToItem(history.size)
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                command = spoken
            }
        }
    }

    fun openAccessibilitySettings() {
        try {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Throwable) {
            Toast.makeText(context, "Could not open Accessibility settings.", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchSpeech() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak a command for Ultron")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            speechLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                context,
                "No speech recognition app is available on this device.",
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Throwable) {
            Toast.makeText(context, "Speech recognition is not available.", Toast.LENGTH_SHORT).show()
        }
    }

    fun startRun() {
        val goal = command.trim()
        if (goal.isEmpty() || running) return
        activeGoal = goal
        stoppedByUser = false
        confirmDismissed = false
        command = ""
        runJob?.cancel()
        runJob = scope.launch { loop.run(goal) }
    }

    fun stopRun() {
        stoppedByUser = true
        runJob?.cancel()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Ultron",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!accessibilityOn) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = UltronAmber
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Accessibility is off",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Ultron needs it to read the screen and act for you.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Button(
                            onClick = { openAccessibilitySettings() },
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("Turn on")
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                item {
                    Text(
                        text = "Steps",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp)
                    )
                }
                if (history.isEmpty()) {
                    item {
                        Text(
                            text = "No steps yet. Type a command or tap the mic to start.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    items(history) { line ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Text(
                                text = line,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            StateCard(
                state = state,
                stoppedByUser = stoppedByUser,
                confirmDismissed = confirmDismissed
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = command,
                    onValueChange = { command = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Type a command...") },
                    shape = RoundedCornerShape(16.dp),
                    maxLines = 3,
                    trailingIcon = {
                        IconButton(
                            onClick = { launchSpeech() },
                            enabled = !running
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Speak a command"
                            )
                        }
                    }
                )

                if (running) {
                    FilledTonalButton(
                        onClick = { stopRun() },
                        modifier = Modifier.size(68.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = "Stop",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                } else {
                    Button(
                        onClick = { startRun() },
                        enabled = command.isNotBlank(),
                        modifier = Modifier.size(68.dp),
                        shape = CircleShape,
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = "Run",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }
    }

    val waiting = state as? AgentState.WaitingConfirm
    if (waiting != null && !confirmDismissed) {
        AlertDialog(
            onDismissRequest = { confirmDismissed = true },
            title = { Text("Ultron needs your confirmation") },
            text = {
                Text(
                    text = waiting.reason.ifBlank { "Do you want to continue with this action?" },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        // Hide the dialog at once. A new WaitingConfirm state will show it again.
                        confirmDismissed = true
                        stoppedByUser = false
                        runJob?.cancel()
                        runJob = scope.launch {
                            loop.resumeAfterConfirm(activeGoal, history.toList())
                        }
                    }
                ) {
                    Text("Yes")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDismissed = true }) {
                    Text("No")
                }
            }
        )
    }
}

/** Shows the current loop state in a compact card. Long text scrolls inside the card. */
@Composable
private fun StateCard(
    state: AgentState,
    stoppedByUser: Boolean,
    confirmDismissed: Boolean
) {
    val isFailed = state is AgentState.Failed
    val containerColor = if (isFailed) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (isFailed) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 190.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (state) {
                AgentState.Idle -> {
                    StateLabel("Ready")
                    Text(
                        text = "Type a command or tap the mic.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                AgentState.Thinking -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Thinking...",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                is AgentState.Acting -> {
                    StateLabel("Acting")
                    Text(
                        text = state.description,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                is AgentState.Spoken -> {
                    StateLabel("Ultron")
                    Text(
                        text = state.message.ifBlank { "(empty reply)" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                is AgentState.WaitingConfirm -> {
                    StateLabel("Confirm")
                    Text(
                        text = if (confirmDismissed) {
                            "Confirmation cancelled. Start a new command when ready."
                        } else {
                            "Waiting for your confirmation..."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                is AgentState.Finished -> {
                    StateLabel("Finished")
                    Text(
                        text = state.message.ifBlank { "Done" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                is AgentState.Failed -> {
                    StateLabel("Failed")
                    Text(
                        text = if (stoppedByUser) "Stopped." else state.message.ifBlank { "Something went wrong." },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun StateLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.primary
    )
}
