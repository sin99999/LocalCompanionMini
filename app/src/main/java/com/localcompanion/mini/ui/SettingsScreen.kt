package com.localcompanion.mini.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.localcompanion.mini.R
import com.localcompanion.mini.chat.CharacterDef
import com.localcompanion.mini.chat.CharacterStore
import com.localcompanion.mini.chat.ChatEngine
import com.localcompanion.mini.chat.ChatStore
import com.localcompanion.mini.chat.ReasoningPref
import com.localcompanion.mini.model.ModelCatalog
import com.localcompanion.mini.speech.SpeechReader

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onDownload: () -> Unit,
    onImport: (Uri) -> Unit,
    onModelSelected: (String) -> Unit,
    onCharactersChanged: () -> Unit,
    onNeedReload: () -> Unit,
    busy: Boolean,
) {
    val context = LocalContext.current
    val characterStore = remember { CharacterStore(context) }
    val catalog = remember { ModelCatalog(context) }
    var refresh by remember { mutableIntStateOf(0) }
    val characters = remember(refresh) { characterStore.all() }
    val activeCharId = remember(refresh) { characterStore.activeId() }
    val models = remember(refresh) { catalog.list() }
    val activeModel = remember(refresh) { catalog.activeName() }
    var ttsOn by remember { mutableStateOf(SpeechReader.isEnabled(context)) }
    var reasoningOn by remember { mutableStateOf(ReasoningPref.isOn(context)) }
    // null = closed; id blank = add; otherwise edit that character.
    var editor by remember { mutableStateOf<CharacterDef?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImport(uri) }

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
            Text(stringResource(R.string.settings_characters), style = MaterialTheme.typography.titleMedium)
            characters.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = c.id == activeCharId,
                        enabled = !busy,
                        onClick = {
                            // ChatBus.busy lags (main post); check the real lock too.
                            if (ChatEngine.isBusy()) return@RadioButton
                            characterStore.setActive(c.id)
                            refresh++
                            onCharactersChanged()
                        },
                    )
                    Text(c.name, modifier = Modifier.weight(1f))
                    if (c.id != CharacterStore.DEFAULT_ID) {
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                if (ChatEngine.isBusy()) return@TextButton
                                editor = c
                            },
                        ) { Text(stringResource(R.string.action_edit)) }
                        TextButton(
                            enabled = !busy,
                            onClick = {
                                if (ChatEngine.isBusy()) return@TextButton
                                characterStore.delete(c.id)
                                ChatStore(context).deleteCharacter(c.id)
                                refresh++
                                onCharactersChanged()
                            },
                        ) { Text(stringResource(R.string.action_delete)) }
                    }
                }
            }
            TextButton(
                enabled = !busy,
                onClick = { editor = CharacterDef("", "", "") },
            ) {
                Text(stringResource(R.string.action_add))
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Text(stringResource(R.string.settings_model), style = MaterialTheme.typography.titleMedium)
            if (models.isEmpty()) {
                Text(
                    stringResource(R.string.settings_model_none),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            models.forEach { f ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = f.name == activeModel,
                        enabled = !busy,
                        // setActive runs in ChatApp only after the work lock is taken,
                        // so prefs never point at a model that failed to start loading.
                        onClick = { onModelSelected(f.name) },
                    )
                    Column(Modifier.weight(1f)) {
                        Text(f.name)
                        Text(
                            "${f.length() / (1024 * 1024)} MB",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Row(Modifier.padding(top = 4.dp)) {
                Button(onClick = onDownload, enabled = !busy) {
                    Text(stringResource(R.string.action_download))
                }
                Button(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    enabled = !busy,
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(stringResource(R.string.action_import))
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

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

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            GenSettingsPane(busy = busy, onNeedReload = onNeedReload)

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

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
                    checked = ttsOn,
                    onCheckedChange = {
                        ttsOn = it
                        SpeechReader.setEnabled(context, it)
                    },
                )
            }
        }
    }

    val editing = editor
    if (editing != null) {
        val isAdd = editing.id.isEmpty()
        var name by remember(editing.id, editing.name) { mutableStateOf(editing.name) }
        var persona by remember(editing.id, editing.persona) { mutableStateOf(editing.persona) }
        AlertDialog(
            onDismissRequest = { editor = null },
            title = {
                Text(
                    stringResource(
                        if (isAdd) R.string.settings_character_add_title
                        else R.string.settings_character_edit_title,
                    ),
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        placeholder = { Text(stringResource(R.string.character_name_hint)) },
                    )
                    OutlinedTextField(
                        value = persona,
                        onValueChange = { persona = it },
                        minLines = 3,
                        maxLines = 6,
                        placeholder = { Text(stringResource(R.string.character_persona_hint)) },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isBlank() || ChatEngine.isBusy()) return@TextButton
                        if (isAdd) {
                            val c = characterStore.add(name, persona)
                            characterStore.setActive(c.id)
                        } else if (!characterStore.update(editing.id, name, persona)) {
                            return@TextButton
                        }
                        editor = null
                        refresh++
                        onCharactersChanged()
                    },
                ) {
                    Text(
                        stringResource(if (isAdd) R.string.action_add else R.string.action_save),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { editor = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
