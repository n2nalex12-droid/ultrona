package com.ultron.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ultron.app.data.SettingsRepository
import com.ultron.app.providers.ProviderRegistry

/**
 * Settings: provider picker, API key, model, base URL override, and the risky-action switch.
 * All values are saved through the existing SettingsRepository methods.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: SettingsRepository,
    onBack: () -> Unit
) {
    val appSettings by settings.settings.collectAsStateWithLifecycle()
    val providers = ProviderRegistry.all
    val spec = ProviderRegistry.byId(appSettings.providerId)
    val initial = remember(spec.id) { settings.getProviderSettings(spec.id) }

    var expanded by remember { mutableStateOf(false) }
    var apiKey by remember(spec.id) { mutableStateOf("") }
    var keySaved by remember(spec.id) { mutableStateOf(false) }
    var model by remember(spec.id) { mutableStateOf(initial.model) }
    var baseUrl by remember(spec.id) { mutableStateOf(initial.baseUrlOverride) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Provider picker: name only, check mark on the current provider.
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded }
            ) {
                OutlinedTextField(
                    value = spec.displayName,
                    onValueChange = {},
                    readOnly = true,
                    singleLine = true,
                    label = { Text("Provider") },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                    },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    providers.forEach { provider ->
                        val isCurrent = provider.id == appSettings.providerId
                        DropdownMenuItem(
                            text = { Text(provider.displayName) },
                            onClick = {
                                // Save the provider, then its default model and base URL.
                                settings.setProvider(provider.id)
                                settings.saveProviderConfig(
                                    provider.id,
                                    provider.defaultModel,
                                    provider.baseUrl
                                )
                                apiKey = ""
                                keySaved = false
                                model = provider.defaultModel
                                baseUrl = provider.baseUrl
                                expanded = false
                            },
                            leadingIcon = {
                                if (isCurrent) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = "Current provider",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    Spacer(modifier = Modifier.size(24.dp))
                                }
                            }
                        )
                    }
                }
            }

            // API key: masked input with a Save button next to it.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = {
                        apiKey = it
                        keySaved = false
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text(spec.keyLabel) },
                    placeholder = { Text(spec.keyHint.ifBlank { "Paste your API key" }) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation()
                )
                Button(
                    onClick = {
                        settings.setApiKey(spec.id, apiKey)
                        apiKey = ""
                        keySaved = true
                    },
                    enabled = apiKey.isNotBlank()
                ) {
                    Text("Save")
                }
            }
            if (keySaved) {
                Text(
                    text = "Key saved",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // Model name with its own Save button.
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Model") },
                singleLine = true
            )
            Button(
                onClick = {
                    val storedBase = settings.getProviderSettings(spec.id).baseUrlOverride
                    settings.saveProviderConfig(spec.id, model, storedBase)
                    val saved = settings.getProviderSettings(spec.id)
                    model = saved.model
                    baseUrl = saved.baseUrlOverride
                }
            ) {
                Text("Save model")
            }

            // Base URL override with its own Save button.
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Base URL override") },
                placeholder = { Text("Leave empty for default") },
                singleLine = true
            )
            Button(
                onClick = {
                    val storedModel = settings.getProviderSettings(spec.id).model
                    settings.saveProviderConfig(spec.id, storedModel, baseUrl)
                    val saved = settings.getProviderSettings(spec.id)
                    model = saved.model
                    baseUrl = saved.baseUrlOverride
                }
            ) {
                Text("Save URL")
            }

            // Risky-action confirmation switch.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Confirm before risky actions",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = appSettings.confirmAllActions,
                    onCheckedChange = { settings.setConfirmAllActions(it) }
                )
            }

            Text(
                text = "Ultron needs the accessibility service to act on your screen.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
