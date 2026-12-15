package com.localcompanion.mini.ui

import android.Manifest
import android.content.pm.PackageManager
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localcompanion.mini.R
import com.localcompanion.mini.chat.ChatFontPref
import com.localcompanion.mini.chat.ChatImageCodec
import com.localcompanion.mini.chat.ChatImagePrep
import com.localcompanion.mini.chat.ChatStore
import com.localcompanion.mini.remote.RemoteAudioPlayer
import com.localcompanion.mini.remote.RemoteCallException
import com.localcompanion.mini.remote.RemoteCharacter
import com.localcompanion.mini.remote.RemoteChatController
import com.localcompanion.mini.remote.RemoteHttpClient
import com.localcompanion.mini.remote.RemoteSettingsStore
import com.localcompanion.mini.speech.SpeechInput
import com.localcompanion.mini.speech.SpeechReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatApp() {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    ChatFontPref.ensureLoaded(context)
    val fontSp by ChatFontPref.sp.collectAsState()
    val readingStyle = chatReadingStyle(fontSp)
    val lines by ChatBus.lines.collectAsState()
    val status by ChatBus.status.collectAsState()
    val busy by ChatBus.busy.collectAsState()
    val growProposal by ChatBus.growProposal.collectAsState()
    val imageAttachEnabled by ChatBus.imageAttachEnabled.collectAsState()
    val canReconnect by ChatBus.canReconnect.collectAsState()
    val draftRestore by ChatBus.draftRestore.collectAsState()

    var draft by remember { mutableStateOf("") }
    var pendingImage by remember { mutableStateOf<String?>(null) }
    var listening by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var showCharMenu by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(false) }
    var charName by remember { mutableStateOf("AI") }
    var characters by remember { mutableStateOf<List<RemoteCharacter>>(emptyList()) }
    val listState = rememberLazyListState()
    val pcVoice by RemoteAudioPlayer.active.collectAsState()
    val deviceVoice by SpeechReader.active.collectAsState()
    val micActions = remember { MicActions() }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) micActions.begin()
        else ChatBus.setStatus(context.getString(R.string.status_mic_denied))
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val encoded = withContext(Dispatchers.IO) { ChatImagePrep.jpegBase64(context, uri) }
            if (encoded == null) {
                ChatBus.setStatus(context.getString(R.string.status_image_failed))
                return@launch
            }
            pendingImage = encoded
            ChatBus.setStatus(context.getString(R.string.status_image_ready))
        }
    }

    suspend fun reloadActiveConversation() {
        withContext(Dispatchers.IO) {
            val s = RemoteSettingsStore.load(context)
            val history = ChatStore(context).use { chat ->
                val convId = chat.displayId(s.selectedPresetFileName)
                if (convId == null) {
                    emptyList()
                } else {
                    chat.recent(convId, 60).map { ChatUiLine(it.role, it.content, it.imageJpeg) }
                }
            }
            withContext(Dispatchers.Main) {
                configured = s.isConfigured
                charName = s.selectedCharacterName
                characters = s.cachedCharacters
                ChatBus.seed(history)
            }
        }
    }

    suspend fun refreshConnectionFromPc() {
        val s = withContext(Dispatchers.IO) { RemoteSettingsStore.load(context) }
        configured = s.isConfigured
        if (!s.isConfigured) {
            ChatBus.setCanReconnect(false)
            ChatBus.setStatus(context.getString(R.string.status_need_connection))
            return
        }
        ChatBus.setStatus(context.getString(R.string.status_connecting))
        withContext(Dispatchers.IO) {
            try {
                val health = RemoteHttpClient.fetchHealth(s.endpoint, s.token)
                val list = RemoteHttpClient.fetchCharacters(s.endpoint, s.token)
                RemoteSettingsStore.saveCharacters(context, list)
                val updated = RemoteSettingsStore.load(context)
                withContext(Dispatchers.Main) {
                    configured = updated.isConfigured
                    charName = updated.selectedCharacterName
                    characters = updated.cachedCharacters
                    ChatBus.setImageAttachEnabled(health.imageAttachEnabled)
                    ChatBus.setCanReconnect(false)
                    ChatBus.setStatus(
                        if (health.imageAttachEnabled) {
                            context.getString(R.string.status_connected)
                        } else {
                            context.getString(R.string.status_image_pc_off)
                        },
                    )
                }
            } catch (ex: RemoteCallException) {
                ChatBus.setCanReconnect(true)
                ChatBus.setStatus(RemoteChatController.describeError(context, ex))
            } catch (_: Exception) {
                ChatBus.setCanReconnect(true)
                ChatBus.setStatus(context.getString(R.string.status_connect_failed))
            }
        }
        reloadActiveConversation()
    }

    LaunchedEffect(Unit) {
        reloadActiveConversation()
        refreshConnectionFromPc()
    }

    LaunchedEffect(showSettings, showHistory) {
        if (showSettings || showHistory) {
            SpeechInput.cancel()
            listening = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { SpeechInput.cancel() }
    }

    LaunchedEffect(lines.size, lines.lastOrNull()?.text?.length) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }

    LaunchedEffect(draftRestore) {
        val restore = draftRestore ?: return@LaunchedEffect
        if (draft.isBlank() && pendingImage.isNullOrBlank()) {
            draft = restore.text
            pendingImage = restore.imageBase64
        }
        ChatBus.clearDraftRestore()
    }

    LaunchedEffect(imageAttachEnabled) {
        if (!imageAttachEnabled && !pendingImage.isNullOrBlank()) {
            pendingImage = null
            ChatBus.setStatus(context.getString(R.string.status_image_pc_off))
        }
    }

    fun restoreAfterListen(previous: String) {
        listening = false
        ChatBus.setStatus(previous)
    }

    fun beginListen() {
        val base = draft
        val previous = status
        val started = SpeechInput.start(
            context,
            onPartial = { draft = joinSpoken(base, it) },
            onResult = {
                draft = joinSpoken(base, it)
                restoreAfterListen(previous)
            },
            onEnd = { restoreAfterListen(previous) },
            onError = { code ->
                listening = false
                val msg = if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    context.getString(R.string.status_mic_denied)
                } else {
                    context.getString(R.string.status_mic_failed)
                }
                ChatBus.setStatus(msg)
            },
        )
        if (!started) {
            listening = false
            ChatBus.setStatus(context.getString(R.string.status_mic_unavailable))
            return
        }
        listening = true
        ChatBus.setStatus(context.getString(R.string.status_listening))
    }

    micActions.begin = { beginListen() }

    fun toggleMic() {
        if (busy || RemoteChatController.isBusy()) return
        if (listening) {
            SpeechInput.finish()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        beginListen()
    }

    fun sendDraft() {
        if (listening) {
            SpeechInput.cancel()
            listening = false
        }
        val t = draft.trim()
        val image = pendingImage
        if ((t.isEmpty() && image.isNullOrBlank()) || busy || RemoteChatController.isBusy()) return
        keyboard?.hide()
        if (!RemoteChatController.send(context, t, scope, image)) return
        draft = ""
        pendingImage = null
    }

    fun pickPhoto() {
        if (busy || listening || RemoteChatController.isBusy()) return
        if (!imageAttachEnabled) {
            ChatBus.setStatus(context.getString(R.string.status_image_pc_off))
            return
        }
        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    fun startFreshChat() {
        if (busy || RemoteChatController.isBusy()) return
        scope.launch {
            withContext(Dispatchers.IO) {
                val charKey = RemoteSettingsStore.activeCharacterKey(context)
                ChatStore(context).use { it.startFresh(charKey) }
            }
            ChatBus.seed(emptyList())
        }
    }

    BackHandler(enabled = showSettings || showHistory) {
        showSettings = false
        showHistory = false
    }

    when {
        showSettings -> SettingsScreen(
            onBack = {
                showSettings = false
                scope.launch { reloadActiveConversation() }
            },
            onConnectionUpdated = {
                scope.launch { reloadActiveConversation() }
            },
            busy = busy,
        )
        showHistory -> HistoryScreen(
            onBack = { showHistory = false },
            onOpened = {
                showHistory = false
                scope.launch { reloadActiveConversation() }
            },
            onListChanged = {
                scope.launch { reloadActiveConversation() }
            },
            busy = busy,
        )
        else -> Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Box {
                            Text(
                                text = if (characters.size > 1) "$charName ▾" else charName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable(enabled = !busy && characters.size > 1) {
                                    if (!RemoteChatController.isBusy()) showCharMenu = true
                                },
                            )
                            DropdownMenu(
                                expanded = showCharMenu,
                                onDismissRequest = { showCharMenu = false },
                            ) {
                                characters.forEach { c ->
                                    DropdownMenuItem(
                                        text = { Text(c.name) },
                                        onClick = {
                                            showCharMenu = false
                                            if (RemoteChatController.isBusy()) return@DropdownMenuItem
                                            RemoteSettingsStore.selectCharacter(context, c)
                                            scope.launch { reloadActiveConversation() }
                                        },
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        TextButton(
                            onClick = { startFreshChat() },
                            enabled = !busy,
                        ) {
                            Text(stringResource(R.string.action_new_chat))
                        }
                        TextButton(
                            onClick = {
                                if (busy || RemoteChatController.isBusy()) return@TextButton
                                showHistory = true
                            },
                            enabled = !busy,
                        ) {
                            Text(stringResource(R.string.action_history))
                        }
                        TextButton(onClick = { showSettings = true }) {
                            Text(stringResource(R.string.action_settings))
                        }
                    },
                )
            },
        ) { inner ->
            Column(
                Modifier
                    .padding(inner)
                    .fillMaxSize()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        status,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (configured && canReconnect && !busy) {
                        TextButton(onClick = { scope.launch { refreshConnectionFromPc() } }) {
                            Text(stringResource(R.string.action_reconnect))
                        }
                    }
                    if (!configured) {
                        TextButton(onClick = { showSettings = true }) {
                            Text(stringResource(R.string.action_open_settings))
                        }
                    }
                }
                LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(lines) { line ->
                        ChatBubble(line, readingStyle)
                    }
                }
                if (!pendingImage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PhotoThumb(
                            jpeg = ChatImageCodec.jpegFromBase64(pendingImage),
                            modifier = Modifier
                                .weight(1f)
                                .height(72.dp),
                        )
                        TextButton(
                            onClick = { pendingImage = null },
                            enabled = !busy && configured,
                        ) {
                            Text(stringResource(R.string.action_clear_image))
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { toggleMic() },
                        enabled = !busy && configured,
                    ) {
                        Text(
                            stringResource(
                                if (listening) R.string.action_voice_input_stop else R.string.action_voice_input,
                            ),
                        )
                    }
                    TextButton(
                        onClick = { pickPhoto() },
                        enabled = !busy && configured && !listening && imageAttachEnabled,
                    ) {
                        Text(stringResource(R.string.action_attach_image))
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { if (!busy && !listening) draft = it },
                        modifier = Modifier.weight(1f),
                        enabled = !busy && configured,
                        readOnly = listening,
                        singleLine = false,
                        maxLines = 4,
                        textStyle = readingStyle,
                        placeholder = {
                            Text(
                                stringResource(R.string.hint_message),
                                style = readingStyle,
                            )
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendDraft() }),
                    )
                    Button(
                        onClick = { sendDraft() },
                        enabled = !busy && configured && (draft.isNotBlank() || !pendingImage.isNullOrBlank()),
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text(stringResource(R.string.action_send)) }
                    Button(
                        onClick = {
                            if (growProposal != null) {
                                RemoteChatController.decideGrow(context, false, scope)
                            } else {
                                RemoteChatController.stop(context)
                            }
                        },
                        enabled = busy || pcVoice || deviceVoice,
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text(stringResource(R.string.action_stop)) }
                }
            }
        }
    }

    val proposal = growProposal
    if (proposal != null) {
        AlertDialog(
            onDismissRequest = { RemoteChatController.decideGrow(context, false, scope) },
            title = { Text(stringResource(R.string.grow_confirm_title)) },
            text = {
                Column(
                    Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(R.string.grow_confirm_body, proposal.characterName))
                    if (proposal.reason.isNotEmpty()) {
                        Text(proposal.reason, modifier = Modifier.padding(top = 8.dp))
                    }
                    if (proposal.diffPreview.isNotEmpty()) {
                        Text(proposal.diffPreview, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { RemoteChatController.decideGrow(context, true, scope) }) {
                    Text(stringResource(R.string.grow_approve))
                }
            },
            dismissButton = {
                TextButton(onClick = { RemoteChatController.decideGrow(context, false, scope) }) {
                    Text(stringResource(R.string.grow_reject))
                }
            },
        )
    }
}

@Composable
private fun ChatBubble(line: ChatUiLine, readingStyle: TextStyle) {
    val fromUser = line.role == "user"
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        contentAlignment = if (fromUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        if (fromUser) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(
                    topStart = 14.dp,
                    topEnd = 14.dp,
                    bottomStart = 14.dp,
                    bottomEnd = 4.dp,
                ),
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    if (line.imageJpeg != null) {
                        PhotoThumb(
                            jpeg = line.imageJpeg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .padding(bottom = 6.dp),
                        )
                    }
                    Text(
                        text = line.text.ifBlank { "…" },
                        style = readingStyle,
                    )
                }
            }
        } else {
            ChatMessageBody(
                text = line.text,
                style = readingStyle,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun PhotoThumb(jpeg: ByteArray?, modifier: Modifier = Modifier) {
    val bitmap = remember(jpeg) {
        jpeg?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
    } ?: return
    Image(
        bitmap = bitmap.asImageBitmap(),
        contentDescription = stringResource(R.string.photo_preview),
        modifier = modifier,
        contentScale = ContentScale.Crop,
    )
}

private class MicActions {
    var begin: () -> Unit = {}
}

private fun joinSpoken(base: String, spoken: String): String {
    val extra = spoken.trim()
    if (extra.isEmpty()) return base
    if (base.isBlank()) return extra
    return base.trimEnd() + " " + extra
}
