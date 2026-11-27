package com.localcompanion.mini.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.localcompanion.mini.chat.ChatEngine
import com.localcompanion.mini.chat.GenPref
import com.localcompanion.mini.chat.GenSettings
import com.localcompanion.mini.engine.LlamaBridge
import java.util.Locale

@Composable
fun GenSettingsPane(
    busy: Boolean,
    onNeedReload: () -> Unit,
) {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val cur = remember(tick) { GenPref.read(context) }
    var temperature by remember(tick) { mutableStateOf(cur.temperature) }
    var topK by remember(tick) { mutableIntStateOf(cur.topK) }
    var topP by remember(tick) { mutableStateOf(cur.topP) }
    var nCtx by remember(tick) { mutableIntStateOf(cur.nCtx) }
    var maxTokens by remember(tick) { mutableIntStateOf(cur.maxTokens) }

    fun persist(next: GenSettings) {
        val s = GenSettings.clamp(next.temperature, next.topK, next.topP, next.nCtx, next.maxTokens)
        GenPref.write(context, s)
        temperature = s.temperature
        topK = s.topK
        topP = s.topP
        nCtx = s.nCtx
        maxTokens = s.maxTokens
    }

    fun gated(block: () -> Unit) {
        if (busy || ChatEngine.isBusy()) return
        block()
    }

    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.settings_gen), style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.settings_gen_body),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Text(
            stringResource(R.string.settings_gen_temp, String.format(Locale.US, "%.2f", temperature)),
            style = MaterialTheme.typography.bodySmall,
        )
        Slider(
            value = temperature,
            onValueChange = { if (!busy) temperature = it },
            onValueChangeFinished = {
                gated {
                    persist(GenSettings(temperature, topK, topP, nCtx, maxTokens))
                }
            },
            enabled = !busy,
            valueRange = 0f..2f,
            steps = 39,
        )
        Text(
            stringResource(R.string.settings_gen_topk, topK),
            style = MaterialTheme.typography.bodySmall,
        )
        Slider(
            value = topK.toFloat(),
            onValueChange = { if (!busy) topK = it.toInt().coerceIn(1, 100) },
            onValueChangeFinished = {
                gated { persist(GenSettings(temperature, topK, topP, nCtx, maxTokens)) }
            },
            enabled = !busy,
            valueRange = 1f..100f,
            steps = 98,
        )
        Text(
            stringResource(R.string.settings_gen_topp, String.format(Locale.US, "%.2f", topP)),
            style = MaterialTheme.typography.bodySmall,
        )
        Slider(
            value = topP,
            onValueChange = { if (!busy) topP = it },
            onValueChangeFinished = {
                gated { persist(GenSettings(temperature, topK, topP, nCtx, maxTokens)) }
            },
            enabled = !busy,
            valueRange = 0.05f..1f,
            steps = 18,
        )
        Text(
            stringResource(R.string.settings_gen_tokens, maxTokens),
            style = MaterialTheme.typography.bodySmall,
        )
        Slider(
            value = maxTokens.toFloat(),
            onValueChange = { if (!busy) maxTokens = it.toInt().coerceIn(64, 512) },
            onValueChangeFinished = {
                gated { persist(GenSettings(temperature, topK, topP, nCtx, maxTokens)) }
            },
            enabled = !busy,
            valueRange = 64f..512f,
            steps = 7,
        )
        Text(
            stringResource(R.string.settings_gen_ctx),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            stringResource(R.string.settings_gen_ctx_body),
            style = MaterialTheme.typography.bodySmall,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            for (c in GenSettings.ctxChoices) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 4.dp),
                ) {
                    RadioButton(
                        selected = nCtx == c,
                        enabled = !busy,
                        onClick = {
                            gated {
                                val old = GenPref.read(context).nCtx
                                persist(GenSettings(temperature, topK, topP, c, maxTokens))
                                if (c != old && LlamaBridge.isLoaded() && LlamaBridge.loadedCtx != c) {
                                    onNeedReload()
                                }
                            }
                        },
                    )
                    Text("$c")
                }
            }
        }
        TextButton(
            enabled = !busy,
            onClick = {
                gated {
                    val oldCtx = GenPref.read(context).nCtx
                    val d = GenPref.reset(context)
                    tick++
                    if (d.nCtx != oldCtx && LlamaBridge.isLoaded() && LlamaBridge.loadedCtx != d.nCtx) {
                        onNeedReload()
                    }
                }
            },
        ) {
            Text(stringResource(R.string.action_reset_gen))
        }
    }
}
