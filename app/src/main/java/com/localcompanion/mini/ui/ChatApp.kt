package com.localcompanion.mini.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.localcompanion.mini.R
import com.localcompanion.mini.chat.CharacterStore
import com.localcompanion.mini.chat.ChatEngine
import com.localcompanion.mini.chat.ChatStore
import com.localcompanion.mini.model.ModelCatalog
import com.localcompanion.mini.model.WifiCheck
import com.localcompanion.mini.service.GenerateService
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
    val lines by ChatBus.lines.collectAsState()
    val status by ChatBus.status.collectAsState()
    val busy by ChatBus.busy.collectAsState()
    var draft by remember { mutableStateOf("") }
    var askWifi by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(false) }
    var charName by remember { mutableStateOf(CharacterStore.DEFAULT_NAME) }
    val listState = rememberLazyListState()
    val notifyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    suspend fun seedActiveCharacter() {
        withContext(Dispatchers.IO) {
            val store = CharacterStore(context)
            val active = store.active()
            val chat = ChatStore(context)
            val convId = chat.displayId(active.id)
            val history = if (convId == null) {
                emptyList()
            } else {
                chat.recent(convId, 40).map { ChatUiLine(it.role, it.content) }
            }
            withContext(Dispatchers.Main) {
                charName = active.name
                ChatBus.seed(history)
            }
        }
    }

    LaunchedEffect(Unit) {
        seedActiveCharacter()
        val active = withContext(Dispatchers.IO) {
            val catalog = ModelCatalog(context)
            catalog.cleanupParts()
            catalog.activeFile()
        }
        if (active != null) {
            ChatBus.setStatus(context.getString(R.string.status_ready))
            withContext(Dispatchers.IO) {
                if (!ChatEngine.tryLock()) return@withContext
                try {
                    ChatBus.setBusy(true)
                    val err = ChatEngine.loadIfNeeded(context, active.absolutePath) {
                        ChatBus.setStatus(it)
                    }
                    ChatBus.setStatus(
                        if (err.isEmpty()) context.getString(R.string.status_ready) else err,
                    )
                } finally {
                    ChatEngine.unlock()
                    ChatBus.setBusy(false)
                }
            }
        } else {
            ChatBus.setStatus(context.getString(R.string.status_need_model))
        }
    }
    LaunchedEffect(lines.size, lines.lastOrNull()?.text?.length) {
        if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex)
    }

    fun ensureNotifyThen(block: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 33) {
            val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!ok) {
                notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        block()
    }

    // Assumes the work lock is already held.
    fun startLocked(action: String, text: String = "", uri: String = "") {
        ChatBus.setBusy(true)
        val i = Intent(context, GenerateService::class.java)
            .putExtra(GenerateService.EXTRA_ACTION, action)
            .putExtra(GenerateService.EXTRA_TEXT, text)
            .putExtra(GenerateService.EXTRA_URI, uri)
        try {
            ContextCompat.startForegroundService(context, i)
        } catch (t: Throwable) {
            ChatEngine.unlock()
            ChatBus.setBusy(false)
            ChatBus.setStatus(t.javaClass.simpleName)
        }
    }

    fun startService(action: String, text: String = "", uri: String = "") {
        if (!ChatEngine.tryLock()) {
            ChatBus.setStatus(context.getString(R.string.status_busy))
            return
        }
        startLocked(action, text, uri)
    }

    fun sendDraft() {
        val t = draft.trim()
        if (t.isEmpty() || busy) return
        keyboard?.hide()
        ensureNotifyThen {
            draft = ""
            startService(GenerateService.ACTION_CHAT, t)
        }
    }

    fun startFreshChat() {
        if (busy || ChatEngine.isBusy()) return
        scope.launch {
            withContext(Dispatchers.IO) {
                val characterId = CharacterStore(context).active().id
                ChatStore(context).startFresh(characterId)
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
            onBack = { showSettings = false },
            onDownload = {
                if (busy) return@SettingsScreen
                if (!WifiCheck.onWifi(context)) {
                    ChatBus.setStatus(context.getString(R.string.status_wifi))
                    return@SettingsScreen
                }
                askWifi = true
            },
            onImport = { uri: Uri ->
                if (busy) return@SettingsScreen
                showSettings = false
                ensureNotifyThen {
                    startService(GenerateService.ACTION_IMPORT, uri = uri.toString())
                }
            },
            onModelSelected = { name: String ->
                showSettings = false
                ensureNotifyThen {
                    if (!ChatEngine.tryLock()) {
                        ChatBus.setStatus(context.getString(R.string.status_busy))
                    } else {
                        // Write prefs only once the work lock is ours.
                        ModelCatalog(context).setActive(name)
                        startLocked(GenerateService.ACTION_RELOAD)
                    }
                }
            },
            onCharactersChanged = {
                scope.launch { seedActiveCharacter() }
            },
            onNeedReload = {
                ensureNotifyThen {
                    if (!ChatEngine.tryLock()) {
                        ChatBus.setStatus(context.getString(R.string.status_busy))
                    } else {
                        startLocked(GenerateService.ACTION_RELOAD)
                    }
                }
            },
            busy = busy,
        )
        showHistory -> HistoryScreen(
            onBack = { showHistory = false },
            onOpened = {
                showHistory = false
                scope.launch { seedActiveCharacter() }
            },
            onListChanged = {
                scope.launch { seedActiveCharacter() }
            },
            busy = busy,
        )
        else -> Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(charName) },
                    actions = {
                        TextButton(
                            onClick = { startFreshChat() },
                            enabled = !busy,
                        ) {
                            Text(stringResource(R.string.action_new_chat))
                        }
                        TextButton(
                            onClick = {
                                if (busy || ChatEngine.isBusy()) return@TextButton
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
                Text(
                    status,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(lines) { line ->
                        ChatBubble(line)
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { if (!busy) draft = it },
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        singleLine = false,
                        maxLines = 4,
                        placeholder = { Text(stringResource(R.string.hint_message)) },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { sendDraft() }),
                    )
                    Button(
                        onClick = { sendDraft() },
                        enabled = !busy && draft.isNotBlank(),
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text(stringResource(R.string.action_send)) }
                    Button(
                        onClick = {
                            ChatBus.stopRequested = true
                            ChatEngine.stop()
                            SpeechReader.stop()
                            ChatBus.setStatus(context.getString(R.string.status_stopping))
                        },
                        enabled = busy,
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text(stringResource(R.string.action_stop)) }
                }
            }
        }
    }

    if (askWifi) {
        AlertDialog(
            onDismissRequest = { askWifi = false },
            title = { Text(stringResource(R.string.wifi_title)) },
            text = { Text(stringResource(R.string.wifi_body)) },
            confirmButton = {
                TextButton(onClick = {
                    askWifi = false
                    showSettings = false
                    ensureNotifyThen { startService(GenerateService.ACTION_DOWNLOAD) }
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { askWifi = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun ChatBubble(line: ChatUiLine) {
    val fromUser = line.role == "user"
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        contentAlignment = if (fromUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            color = if (fromUser) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            shape = RoundedCornerShape(
                topStart = 14.dp,
                topEnd = 14.dp,
                bottomStart = if (fromUser) 14.dp else 4.dp,
                bottomEnd = if (fromUser) 4.dp else 14.dp,
            ),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(
                text = line.text.ifBlank { "…" },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}
