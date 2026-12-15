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
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.localcompanion.mini.remote.RemoteErrorKind
import com.localcompanion.mini.remote.RemoteHttpClient
import com.localcompanion.mini.remote.RemoteSettingsStore
import com.localcompanion.mini.remote.RemoteVoicevoxSpeaker
import com.localcompanion.mini.speech.SpeechReader
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NameDropdown(
    selectedLabel: String,
    placeholder: String,
    enabled: Boolean,
    options: List<String>,
    onPick: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { if (enabled) expanded = it },
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    ) {
        OutlinedTextField(
            value = selectedLabel,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            singleLine = true,
            placeholder = { Text(placeholder, maxLines = 1) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEachIndexed { index, label ->
                DropdownMenuItem(
                    text = { Text(label) },
                    enabled = enabled,
                    onClick = {
                        expanded = false
                        onPick(index)
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

private fun growErrorText(context: Context, ex: RemoteCallException): String {
    if (ex.statusCode == 404) {
        return context.getString(R.string.settings_grow_need_update)
    }
    return RemoteChatController.describeError(context, ex)
}

private fun speakerErrorText(context: Context, ex: RemoteCallException): String {
    return when (ex.kind) {
        RemoteErrorKind.BAD_REQUEST -> context.getString(R.string.settings_speaker_unknown)
        RemoteErrorKind.FORBIDDEN -> context.getString(R.string.error_voicevox_disabled)
        RemoteErrorKind.SERVER -> if (ex.statusCode == 503) {
            context.getString(R.string.settings_speakers_empty)
        } else {
            RemoteChatController.describeError(context, ex)
        }
        else -> RemoteChatController.describeError(context, ex)
    }
}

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
    var speakers by remember { mutableStateOf<List<RemoteVoicevoxSpeaker>>(emptyList()) }
    var selectedSpeakerId by remember { mutableStateOf(-1) }
    var speakersBusy by remember { mutableStateOf(false) }
    var speakersLoaded by remember { mutableStateOf(false) }
    var speakerStatus by remember { mutableStateOf("") }
    var deviceTtsOn by remember { mutableStateOf(SpeechReader.isEnabled(context)) }
    var reasoningOn by remember { mutableStateOf(ReasoningPref.isOn(context)) }
    var growOn by remember { mutableStateOf(false) }
    var growBusy by remember { mutableStateOf(false) }
    var growLoaded by remember { mutableStateOf(false) }
    var growStatus by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }

    fun loadSpeakers(rawEndpoint: String, rawToken: String) {
        val ep = RemoteEndpointPolicy.validateEndpoint(rawEndpoint)
        val cleanToken = rawToken.trim()
        if (ep !is EndpointValidation.Valid ||
            RemoteEndpointPolicy.isLoopbackEndpoint(ep.normalizedUrl) ||
            cleanToken.length < RemoteEndpointPolicy.MIN_TOKEN_LENGTH
        ) {
            speakers = emptyList()
            selectedSpeakerId = -1
            speakersLoaded = false
            speakerStatus = context.getString(R.string.settings_speakers_need_connection)
            return
        }
        speakersBusy = true
        scope.launch {
            try {
                val listed = withContext(Dispatchers.IO) {
                    RemoteHttpClient.fetchVoicevoxSpeakers(ep.normalizedUrl, cleanToken)
                }
                speakers = listed.speakers
                selectedSpeakerId = listed.speakerId
                speakersLoaded = true
                speakerStatus = if (listed.speakers.isEmpty()) {
                    context.getString(R.string.settings_speakers_empty)
                } else {
                    ""
                }
            } catch (ex: RemoteCallException) {
                speakers = emptyList()
                speakerStatus = speakerErrorText(context, ex)
            } catch (_: Exception) {
                speakers = emptyList()
                speakerStatus = context.getString(R.string.settings_speakers_empty)
            } finally {
                speakersBusy = false
            }
        }
    }

    fun selectSpeaker(rawEndpoint: String, rawToken: String, speakerId: Int) {
        if (speakersBusy || busy || RemoteChatController.isBusy()) return
        val ep = RemoteEndpointPolicy.validateEndpoint(rawEndpoint)
        val cleanToken = rawToken.trim()
        if (ep !is EndpointValidation.Valid || cleanToken.length < RemoteEndpointPolicy.MIN_TOKEN_LENGTH) {
            speakerStatus = context.getString(R.string.settings_speakers_need_connection)
            return
        }
        speakersBusy = true
        scope.launch {
            try {
                val listed = withContext(Dispatchers.IO) {
                    RemoteHttpClient.setVoicevoxSpeaker(ep.normalizedUrl, cleanToken, speakerId)
                }
                speakers = listed.speakers
                selectedSpeakerId = listed.speakerId
                speakerStatus = context.getString(R.string.settings_speaker_saved)
            } catch (ex: RemoteCallException) {
                speakerStatus = speakerErrorText(context, ex)
            } catch (_: Exception) {
                speakerStatus = context.getString(R.string.settings_speakers_empty)
            } finally {
                speakersBusy = false
            }
        }
    }

    fun loadGrow(rawEndpoint: String, rawToken: String) {
        val ep = RemoteEndpointPolicy.validateEndpoint(rawEndpoint)
        val cleanToken = rawToken.trim()
        if (ep !is EndpointValidation.Valid ||
            RemoteEndpointPolicy.isLoopbackEndpoint(ep.normalizedUrl) ||
            cleanToken.length < RemoteEndpointPolicy.MIN_TOKEN_LENGTH
        ) {
            growOn = false
            growLoaded = false
            growStatus = context.getString(R.string.settings_grow_need_connection)
            return
        }
        growBusy = true
        scope.launch {
            try {
                val grow = withContext(Dispatchers.IO) {
                    RemoteHttpClient.fetchCharacterGrow(ep.normalizedUrl, cleanToken)
                }
                growOn = grow.enabled
                growLoaded = true
                growStatus = ""
            } catch (ex: RemoteCallException) {
                growLoaded = false
                growStatus = growErrorText(context, ex)
            } catch (_: Exception) {
                growLoaded = false
                growStatus = context.getString(R.string.settings_grow_failed)
            } finally {
                growBusy = false
            }
        }
    }

    fun setGrow(rawEndpoint: String, rawToken: String, enabled: Boolean) {
        if (growBusy || busy || RemoteChatController.isBusy()) return
        val previous = growOn
        val ep = RemoteEndpointPolicy.validateEndpoint(rawEndpoint)
        val cleanToken = rawToken.trim()
        if (ep !is EndpointValidation.Valid || cleanToken.length < RemoteEndpointPolicy.MIN_TOKEN_LENGTH) {
            growStatus = context.getString(R.string.settings_grow_need_connection)
            return
        }
        growOn = enabled
        growBusy = true
        scope.launch {
            try {
                val grow = withContext(Dispatchers.IO) {
                    RemoteHttpClient.setCharacterGrow(ep.normalizedUrl, cleanToken, enabled)
                }
                growOn = grow.enabled
                growLoaded = true
                growStatus = context.getString(R.string.settings_grow_saved)
            } catch (ex: RemoteCallException) {
                growOn = previous
                growStatus = growErrorText(context, ex)
            } catch (_: Exception) {
                growOn = previous
                growStatus = context.getString(R.string.settings_grow_failed)
            } finally {
                growBusy = false
            }
        }
    }

    LaunchedEffect(Unit) {
        loadSpeakers(initial.endpoint, initial.token)
        loadGrow(initial.endpoint, initial.token)
    }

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
                ChatBus.setImageAttachEnabled(health.imageAttachEnabled)
                ChatBus.setCanReconnect(false)
                ChatBus.setStatus(
                    if (health.imageAttachEnabled) {
                        context.getString(R.string.status_connected)
                    } else {
                        context.getString(R.string.status_image_pc_off)
                    },
                )
                onConnectionUpdated()
                loadSpeakers(ep.normalizedUrl, cleanToken)
                loadGrow(ep.normalizedUrl, cleanToken)
            } catch (ex: RemoteCallException) {
                testStatus = RemoteChatController.describeError(context, ex)
                ChatBus.setCanReconnect(true)
            } catch (_: Exception) {
                testStatus = context.getString(R.string.status_connect_failed)
                ChatBus.setCanReconnect(true)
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
            if (characters.isNotEmpty()) {
                val selectedName = characters
                    .firstOrNull { it.fileName == selectedPreset }
                    ?.name
                    .orEmpty()
                NameDropdown(
                    selectedLabel = selectedName,
                    placeholder = stringResource(R.string.settings_not_selected),
                    enabled = !busy && !testing,
                    options = characters.map { it.name },
                    onPick = { index ->
                        val picked = characters[index]
                        if (picked.fileName == selectedPreset) return@NameDropdown
                        if (RemoteChatController.isBusy()) return@NameDropdown
                        RemoteSettingsStore.selectCharacter(context, picked)
                        selectedPreset = picked.fileName
                        onConnectionUpdated()
                    },
                )
            }
            Text(
                stringResource(R.string.settings_grow),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.settings_grow_body),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = growOn,
                    onCheckedChange = { setGrow(endpointText, tokenText, it) },
                    enabled = growLoaded && !growBusy && !busy && !testing,
                )
            }
            if (growStatus.isNotEmpty()) {
                Text(growStatus, style = MaterialTheme.typography.bodySmall)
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
            Text(
                stringResource(R.string.settings_speakers),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                stringResource(R.string.settings_speakers_hint),
                style = MaterialTheme.typography.bodySmall,
            )
            if (speakerStatus.isNotEmpty()) {
                Text(speakerStatus, style = MaterialTheme.typography.bodySmall)
            }
            if (speakersLoaded && speakers.isEmpty() && speakerStatus.isEmpty()) {
                Text(
                    stringResource(R.string.settings_speakers_empty),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (speakers.isNotEmpty()) {
                val speakerLabels = speakers.map {
                    stringResource(R.string.settings_speaker_style, it.name, it.style)
                }
                val selectedIndex = speakers.indexOfFirst { it.id == selectedSpeakerId }
                NameDropdown(
                    selectedLabel = if (selectedIndex >= 0) speakerLabels[selectedIndex] else "",
                    placeholder = stringResource(R.string.settings_not_selected),
                    enabled = !speakersBusy && !busy && !testing,
                    options = speakerLabels,
                    onPick = { index ->
                        val picked = speakers[index]
                        if (picked.id == selectedSpeakerId) return@NameDropdown
                        selectSpeaker(endpointText, tokenText, picked.id)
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
