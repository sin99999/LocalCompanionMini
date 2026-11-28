package com.localcompanion.mini.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.localcompanion.mini.R
import com.localcompanion.mini.chat.ChatFontPref
import com.localcompanion.mini.chat.ChatFontScale
import com.localcompanion.mini.chat.ReasoningPref
import com.localcompanion.mini.remote.EndpointValidation
import com.localcompanion.mini.remote.PairingParseResult
import com.localcompanion.mini.remote.RemoteCallException
import com.localcompanion.mini.remote.RemoteChatController
import com.localcompanion.mini.remote.RemoteEndpointPolicy
import com.localcompanion.mini.remote.RemoteHttpClient
import com.localcompanion.mini.remote.RemoteSettingsStore
import com.localcompanion.mini.speech.SpeechReader
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun pairingErrorText(context: Context, reason: String): String {
    val key = if (reason == "loopback") R.string.error_loopback else R.string.status_pairing_invalid
    return context.getString(key)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onConnectionUpdated: () -> Unit,
    busy: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ChatFontPref.ensureLoaded(context)
    val fontSp by ChatFontPref.sp.collectAsState()
    val initial = remember { RemoteSettingsStore.load(context) }

    var endpointText by remember { mutableStateOf(initial.endpoint) }
    var tokenText by remember { mutableStateOf(initial.token) }
    var tokenVisible by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf("") }

    var characters by remember { mutableStateOf(initial.cachedCharacters) }
    var selectedPreset by remember { mutableStateOf(initial.selectedPresetFileName) }
    var voicevoxOn by remember { mutableStateOf(initial.voicevoxEnabled) }
    var deviceTtsOn by remember { mutableStateOf(SpeechReader.isEnabled(context)) }
    var reasoningOn by remember { mutableStateOf(ReasoningPref.isOn(context)) }
    var scanning by remember { mutableStateOf(false) }

    fun saveAndTest(rawEndpoint: String, rawToken: String) {
        if (testing || busy || RemoteChatController.isBusy()) return
        val ep = RemoteEndpointPolicy.validateEndpoint(rawEndpoint)
        if (ep !is EndpointValidation.Valid) {
            testStatus = context.getString(R.string.error_invalid_endpoint)
            return
        }
        if (RemoteEndpointPolicy.isLoopbackEndpoint(ep.normalizedUrl)) {
            testStatus = context.getString(R.string.error_loopback)
            return
        }
        val cleanToken = rawToken.trim()
        if (cleanToken.length < RemoteEndpointPolicy.MIN_TOKEN_LENGTH) {
            testStatus = context.getString(R.string.error_token_short)
            return
        }

        endpointText = ep.normalizedUrl
        tokenText = cleanToken
        RemoteSettingsStore.saveConnection(context, ep.normalizedUrl, cleanToken)

        testing = true
        testStatus = context.getString(R.string.status_connecting)
        scope.launch {
            try {
                val (health, chars) = withContext(Dispatchers.IO) {
                    val h = RemoteHttpClient.fetchHealth(ep.normalizedUrl, cleanToken)
                    val c = RemoteHttpClient.fetchCharacters(ep.normalizedUrl, cleanToken)
                    RemoteSettingsStore.saveCharacters(context, c)
                    h to c
                }
                val reloaded = RemoteSettingsStore.load(context)
                characters = reloaded.cachedCharacters
                selectedPreset = reloaded.selectedPresetFileName
                val vvLabel = context.getString(
                    if (health.allowVoicevox && health.voicevoxAvailable) {
                        R.string.status_voicevox_yes
                    } else {
                        R.string.status_voicevox_no
                    },
                )
                testStatus = context.getString(R.string.status_connected_detail, chars.size, vvLabel)
                ChatBus.setStatus(context.getString(R.string.status_connected))
                onConnectionUpdated()
            } catch (ex: RemoteCallException) {
                testStatus = RemoteChatController.describeError(context, ex)
            } catch (_: Exception) {
                testStatus = context.getString(R.string.status_connect_failed)
            } finally {
                testing = false
            }
        }
    }

    fun pastePairingFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
        when (val parsed = RemoteEndpointPolicy.parsePairingPayload(text)) {
            is PairingParseResult.Valid -> saveAndTest(parsed.endpoint, parsed.token)
            is PairingParseResult.Invalid -> {
                testStatus = pairingErrorText(context, parsed.reason)
            }
        }
    }

    if (scanning) {
        PairingScanScreen(
            onBack = { scanning = false },
            onScanned = { raw ->
                scanning = false
                when (val parsed = RemoteEndpointPolicy.parsePairingPayload(raw)) {
                    is PairingParseResult.Valid -> saveAndTest(parsed.endpoint, parsed.token)
                    is PairingParseResult.Invalid -> {
                        testStatus = pairingErrorText(context, parsed.reason)
                    }
                }
            },
        )
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { inner ->
        Column(
            Modifier
                .padding(inner)
                .padding(16.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(stringResource(R.string.settings_connection), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.settings_connection_hint),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
            )
            OutlinedButton(
                onClick = { scanning = true },
                enabled = !testing && !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.action_scan_qr))
            }
            OutlinedButton(
                onClick = { pastePairingFromClipboard() },
                enabled = !testing && !busy,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text(stringResource(R.string.action_paste_pairing))
            }

            OutlinedTextField(
                value = endpointText,
                onValueChange = { endpointText = it },
                label = { Text(stringResource(R.string.settings_endpoint_label)) },
                placeholder = { Text(stringResource(R.string.settings_endpoint_hint)) },
                singleLine = true,
                enabled = !testing && !busy,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            )

            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = tokenText,
                    onValueChange = { tokenText = it },
                    label = { Text(stringResource(R.string.settings_token_label)) },
                    placeholder = { Text(stringResource(R.string.settings_token_hint)) },
                    singleLine = true,
                    enabled = !testing && !busy,
                    visualTransformation = if (tokenVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { tokenVisible = !tokenVisible },
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    Text(
                        stringResource(
                            if (tokenVisible) R.string.action_hide_token else R.string.action_show_token,
                        ),
                    )
                }
            }

            Button(
                onClick = { saveAndTest(endpointText, tokenText) },
                enabled = !testing && !busy,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            ) {
                Text(stringResource(R.string.action_connect_test))
            }

            if (testStatus.isNotBlank()) {
                Text(
                    testStatus,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 14.dp))

            Text(stringResource(R.string.settings_font), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.settings_font_body),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                fontSp.toString(),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Slider(
                value = fontSp.toFloat(),
                onValueChange = { ChatFontPref.setSp(context, it.roundToInt()) },
                valueRange = ChatFontScale.MIN_SP.toFloat()..ChatFontScale.MAX_SP.toFloat(),
                steps = ChatFontScale.MAX_SP - ChatFontScale.MIN_SP - 1,
            )
            Text(
                stringResource(R.string.settings_font_preview),
                style = chatReadingStyle(fontSp),
                modifier = Modifier.padding(bottom = 4.dp),
            )

            HorizontalDivider(Modifier.padding(vertical = 14.dp))

            Text(stringResource(R.string.settings_characters), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.settings_characters_hint),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
            )
            characters.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = c.fileName == selectedPreset,
                        enabled = !busy && !testing,
                        onClick = {
                            if (RemoteChatController.isBusy()) return@RadioButton
                            RemoteSettingsStore.selectCharacter(context, c)
                            selectedPreset = c.fileName
                            onConnectionUpdated()
                        },
                    )
                    Text(c.name, modifier = Modifier.weight(1f))
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 14.dp))

            Text(stringResource(R.string.settings_reasoning), style = MaterialTheme.typography.titleMedium)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_reasoning_body),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = reasoningOn,
                    onCheckedChange = {
                        reasoningOn = it
                        ReasoningPref.setOn(context, it)
                    },
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 14.dp))

            Text(stringResource(R.string.settings_voicevox), style = MaterialTheme.typography.titleMedium)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_voicevox_body),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = voicevoxOn,
                    onCheckedChange = {
                        voicevoxOn = it
                        RemoteSettingsStore.setVoicevoxEnabled(context, it)
                    },
                )
            }

            HorizontalDivider(Modifier.padding(vertical = 14.dp))

            Text(stringResource(R.string.settings_tts), style = MaterialTheme.typography.titleMedium)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_tts_body),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = deviceTtsOn,
                    onCheckedChange = {
                        deviceTtsOn = it
                        SpeechReader.setEnabled(context, it)
                    },
                )
            }
        }
    }
}
