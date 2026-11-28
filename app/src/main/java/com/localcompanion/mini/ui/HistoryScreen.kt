package com.localcompanion.mini.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.localcompanion.mini.R
import com.localcompanion.mini.chat.ChatFontPref
import com.localcompanion.mini.chat.ChatStore
import com.localcompanion.mini.chat.ConversationSummary
import com.localcompanion.mini.remote.RemoteChatController
import com.localcompanion.mini.remote.RemoteSettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onOpened: () -> Unit,
    onListChanged: () -> Unit,
    busy: Boolean,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    ChatFontPref.ensureLoaded(context)
    val fontSp by ChatFontPref.sp.collectAsState()
    val readingStyle = chatReadingStyle(fontSp)
    var refresh by remember { mutableIntStateOf(0) }
    var rows by remember { mutableStateOf<List<ConversationSummary>>(emptyList()) }
    var pendingDelete by remember { mutableStateOf<ConversationSummary?>(null) }

    LaunchedEffect(refresh) {
        rows = withContext(Dispatchers.IO) {
            val characterKey = RemoteSettingsStore.activeCharacterKey(context)
            ChatStore(context).use { it.listConversations(characterKey) }
        }
    }

    fun gated(block: () -> Unit) {
        if (busy || RemoteChatController.isBusy()) return
        block()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.history_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) {
                        Text(stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { inner ->
        if (rows.isEmpty()) {
            Text(
                stringResource(R.string.history_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier
                    .padding(inner)
                    .padding(16.dp),
            )
        } else {
            LazyColumn(
                Modifier
                    .padding(inner)
                    .fillMaxSize(),
            ) {
                items(rows, key = { it.id }) { row ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                gated {
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            val characterKey = RemoteSettingsStore.activeCharacterKey(context)
                                            ChatStore(context).use { it.setActive(characterKey, row.id) }
                                        }
                                        onOpened()
                                    }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            row.title,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = readingStyle,
                        )
                        TextButton(
                            enabled = !busy,
                            onClick = { gated { pendingDelete = row } },
                        ) {
                            Text(stringResource(R.string.action_delete))
                        }
                    }
                }
            }
        }
    }

    val deleting = pendingDelete
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = { Text(stringResource(R.string.history_delete_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        gated {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    val characterKey = RemoteSettingsStore.activeCharacterKey(context)
                                    ChatStore(context).use { it.deleteConversation(characterKey, deleting.id) }
                                }
                                pendingDelete = null
                                refresh++
                                onListChanged()
                            }
                        }
                    },
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
