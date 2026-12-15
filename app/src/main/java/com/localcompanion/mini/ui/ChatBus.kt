package com.localcompanion.mini.ui

import android.os.Handler
import android.os.Looper
import com.localcompanion.mini.remote.ChatDraftRestore
import com.localcompanion.mini.remote.RemoteCharacterGrowProposal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class ChatUiLine(
    val role: String,
    val text: String,
    val imageJpeg: ByteArray? = null,
)

object ChatBus {
    private val main = Handler(Looper.getMainLooper())
    private val _lines = MutableStateFlow<List<ChatUiLine>>(emptyList())
    val lines: StateFlow<List<ChatUiLine>> = _lines
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy
    private val _growProposal = MutableStateFlow<RemoteCharacterGrowProposal?>(null)
    val growProposal: StateFlow<RemoteCharacterGrowProposal?> = _growProposal
    private val _imageAttachEnabled = MutableStateFlow(true)
    val imageAttachEnabled: StateFlow<Boolean> = _imageAttachEnabled
    private val _canReconnect = MutableStateFlow(false)
    val canReconnect: StateFlow<Boolean> = _canReconnect
    private val _draftRestore = MutableStateFlow<ChatDraftRestore?>(null)
    val draftRestore: StateFlow<ChatDraftRestore?> = _draftRestore
    @Volatile
    var stopRequested: Boolean = false

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else main.post(block)
    }

    fun setStatus(v: String) = onMain { _status.value = v }

    fun setBusy(v: Boolean) = onMain {
        _busy.value = v
        if (!v) stopRequested = false
    }

    fun appendUser(text: String, imageJpeg: ByteArray? = null) = onMain {
        _lines.value = _lines.value + ChatUiLine("user", text, imageJpeg)
    }

    fun beginAssistant() = onMain {
        _lines.value = _lines.value + ChatUiLine("assistant", "")
    }

    fun appendAssistant(piece: String) = onMain {
        val cur = _lines.value.toMutableList()
        if (cur.isEmpty() || cur.last().role != "assistant") {
            cur.add(ChatUiLine("assistant", piece))
        } else {
            val last = cur.removeAt(cur.lastIndex)
            cur.add(last.copy(text = last.text + piece))
        }
        _lines.value = cur
    }

    /** Replace the last assistant bubble (used after sanitizing ghost thoughts). */
    fun setAssistantText(text: String) = onMain {
        val cur = _lines.value.toMutableList()
        if (cur.isEmpty() || cur.last().role != "assistant") {
            if (text.isNotBlank()) cur.add(ChatUiLine("assistant", text))
        } else {
            cur[cur.lastIndex] = ChatUiLine("assistant", text)
        }
        _lines.value = cur
    }

    fun finishAssistant() = onMain {
        val cur = _lines.value
        if (cur.isNotEmpty() && cur.last().role == "assistant" && cur.last().text.isBlank()) {
            _lines.value = cur.dropLast(1)
        }
    }

    fun seed(history: List<ChatUiLine>) = onMain {
        _lines.value = history
    }

    fun setGrowProposal(proposal: RemoteCharacterGrowProposal?) = onMain {
        _growProposal.value = proposal
    }

    fun setImageAttachEnabled(enabled: Boolean) = onMain {
        _imageAttachEnabled.value = enabled
    }

    fun setCanReconnect(enabled: Boolean) = onMain {
        _canReconnect.value = enabled
    }

    fun offerDraftRestore(text: String, imageBase64: String?) = onMain {
        _draftRestore.value = ChatDraftRestore(text, imageBase64)
    }

    fun clearDraftRestore() = onMain {
        _draftRestore.value = null
    }
}
