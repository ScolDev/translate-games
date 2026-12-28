package com.ozkan.altyazi.ui.obs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.ozkan.altyazi.R
import com.ozkan.altyazi.obs.ObsConnection
import com.ozkan.altyazi.obs.ObsEndpoint
import com.ozkan.altyazi.obs.ObsError
import com.ozkan.altyazi.obs.ObsUiState
import com.ozkan.altyazi.ui.AppLogo
import com.ozkan.altyazi.ui.isCompactWidth
import com.ozkan.altyazi.ui.theme.AppColors

/** Everything the OBS connect screen can ask for. */
interface ObsActions {
    fun back()
    fun search()
    fun connect(endpoint: ObsEndpoint)
    fun cancel()
    fun submitPassword(password: String)
}

/** Shown until OBS delivers pictures: search progress and results, errors, and manual entry. */
@Composable
fun ObsScreen(state: ObsUiState, actions: ObsActions) {
    BackHandler(onBack = actions::back)

    Column(Modifier.fillMaxSize().background(AppColors.Background)) {
        Header(onBack = actions::back)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 8.dp),
        ) {
            Status(state, actions)
            ManualEntry(saved = state.saved, onConnect = actions::connect)
        }
    }

    val connection = state.connection
    if (connection is ObsConnection.NeedsPassword) {
        PasswordDialog(connection.incorrect, onSubmit = actions::submitPassword, onDismiss = actions::cancel)
    }
}

@Composable
private fun Header(onBack: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back)) }
        Spacer(Modifier.width(4.dp))
        AppLogo(Modifier.size(40.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(stringResource(R.string.obs_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.obs_subtitle), style = MaterialTheme.typography.bodyMedium, color = AppColors.TextSecondary)
        }
    }
}

@Composable
private fun Status(state: ObsUiState, actions: ObsActions) {
    when (val connection = state.connection) {
        ObsConnection.Searching -> Progress(stringResource(R.string.obs_searching), actions::cancel)
        is ObsConnection.Connecting -> Progress(stringResource(R.string.obs_connecting, connection.endpoint.toString()), actions::cancel)
        is ObsConnection.Reconnecting -> Progress(stringResource(R.string.obs_reconnecting, connection.endpoint.toString()), actions::cancel)
        is ObsConnection.Failed -> Failure(connection, onSearch = actions::search)
        ObsConnection.Idle -> {
            if (state.found.isNotEmpty()) {
                Panel {
                    Text(stringResource(R.string.obs_found_title), style = MaterialTheme.typography.titleLarge)
                    state.found.forEach { endpoint ->
                        OutlinedButton(onClick = { actions.connect(endpoint) }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.DesktopWindows, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(endpoint.toString())
                        }
                    }
                }
            }
            OutlinedButton(onClick = actions::search) { Text(stringResource(R.string.obs_search_again)) }
        }
        // The password dialog covers these two states; a streaming session shows the translator instead.
        is ObsConnection.NeedsPassword, is ObsConnection.Streaming -> Unit
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AppColors.Surface,
        border = BorderStroke(1.dp, AppColors.Outline),
        modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun Progress(text: String, onCancel: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = AppColors.Primary)
            Spacer(Modifier.width(14.dp))
            Text(text, modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
        }
    }
}

@Composable
private fun Failure(failed: ObsConnection.Failed, onSearch: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = AppColors.Danger)
            Spacer(Modifier.width(10.dp))
            Text(
                failed.endpoint?.let { stringResource(R.string.obs_failed, it.toString()) } ?: stringResource(R.string.obs_not_found),
                style = MaterialTheme.typography.titleLarge,
            )
        }
        val message = when (failed.error) {
            ObsError.NotFound -> null
            ObsError.Unreachable -> R.string.obs_error_unreachable
            ObsError.UnsupportedVersion -> R.string.obs_error_unsupported_version
            ObsError.Kicked -> R.string.obs_error_kicked
        }
        if (message != null) Text(stringResource(message))
        if (failed.error == ObsError.NotFound || failed.error == ObsError.Unreachable) {
            Text(stringResource(R.string.obs_firewall_hint), style = MaterialTheme.typography.bodyMedium, color = AppColors.TextSecondary)
        }
        Button(onClick = onSearch) { Text(stringResource(R.string.obs_search_again)) }
    }
}

/** Always available, also while a search is running. */
@Composable
private fun ManualEntry(saved: ObsEndpoint?, onConnect: (ObsEndpoint) -> Unit) {
    var host by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf(ObsEndpoint.DEFAULT_PORT.toString()) }
    var invalid by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(saved) {
        if (saved != null && host.isEmpty()) {
            host = saved.host
            port = saved.port.toString()
        }
    }
    val submit = {
        val endpoint = ObsEndpoint.parse(host, port)
        invalid = endpoint == null
        if (endpoint != null) onConnect(endpoint)
    }

    Panel {
        Text(stringResource(R.string.obs_manual_title), style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it; invalid = false },
                label = { Text(stringResource(R.string.obs_field_host)) },
                singleLine = true,
                isError = invalid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = port,
                onValueChange = { port = it; invalid = false },
                label = { Text(stringResource(R.string.obs_field_port)) },
                singleLine = true,
                isError = invalid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
                modifier = Modifier.width(if (isCompactWidth()) 110.dp else 150.dp),
            )
        }
        if (invalid) {
            Text(stringResource(R.string.obs_invalid_address), style = MaterialTheme.typography.bodySmall, color = AppColors.Danger)
        }
        Spacer(Modifier.height(2.dp))
        Button(onClick = submit) { Text(stringResource(R.string.obs_connect)) }
    }
}

@Composable
private fun PasswordDialog(incorrect: Boolean, onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
    // Deliberately not saveable: the password must not end up in the saved instance state.
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppColors.SurfaceHigh,
        icon = { Icon(Icons.Rounded.Lock, null) },
        title = { Text(stringResource(R.string.obs_password_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.obs_password_body))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.obs_field_password)) },
                    singleLine = true,
                    isError = incorrect,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (password.isNotEmpty()) onSubmit(password) }),
                )
                if (incorrect) {
                    Text(stringResource(R.string.obs_password_wrong), style = MaterialTheme.typography.bodySmall, color = AppColors.Danger)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(password) }, enabled = password.isNotEmpty()) { Text(stringResource(R.string.obs_connect)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}
