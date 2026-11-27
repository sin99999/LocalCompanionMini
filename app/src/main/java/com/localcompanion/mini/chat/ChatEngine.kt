package com.localcompanion.mini.chat

import android.content.Context
import com.localcompanion.mini.engine.JniTokenSink
import com.localcompanion.mini.engine.LlamaBridge
import com.localcompanion.mini.ui.ChatBus
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class ReplyResult(val error: String, val text: String)

object ChatEngine {
    const val promptTurns = 6
    private val busy = AtomicBoolean(false)

    fun tryLock(): Boolean = busy.compareAndSet(false, true)

    fun unlock() {
        busy.set(false)
    }

    /** Synchronous truth; ChatBus.busy lags behind because it posts to main. */
    fun isBusy(): Boolean = busy.get()

    fun stop() {
        LlamaBridge.requestStop()
    }

    fun loadIfNeeded(context: Context, path: String, onStatus: (String) -> Unit = {}): String {
        LlamaBridge.ensureInit(context)
        val nCtx = GenPref.read(context).nCtx
        if (LlamaBridge.isLoaded()) {
            if (LlamaBridge.loadedPath == path && LlamaBridge.loadedCtx == nCtx) return ""
            LlamaBridge.unload()
        }
        onStatus("モデルを読み込み中…（初回は数分かかることがあります）")
        val err = LlamaBridge.load(path, nCtx = nCtx, nThreads = 0)
        if (err == "stopped") {
            onStatus("止めました")
            return err
        }
        if (err.isEmpty()) {
            onStatus("読み込み完了 CPU（CUDAなし）")
        }
        return err
    }

    fun reply(
        context: Context,
        store: ChatStore,
        characterId: String,
        conversationId: Long,
        system: String,
        userText: String,
        persistUser: Boolean = true,
        onPiece: (String) -> Unit,
    ): ReplyResult {
        LlamaBridge.ensureInit(context)
        val hist = store.recent(conversationId, promptTurns * 2)
        val past: List<ChatLine>
        val current: String
        if (!persistUser && hist.lastOrNull()?.role == "user") {
            past = hist.dropLast(1)
            current = hist.last().content
        } else {
            past = hist
            current = userText.trim()
            if (persistUser) {
                store.add(conversationId, characterId, "user", userText)
            }
        }
        val useReasoning = ReasoningPref.isOn(context)
        val gen = GenPref.read(context)
        val prompt = PromptBuilder.build(system, past, current, useReasoning)
        val count = AtomicInteger(0)
        ChatBus.setStatus("生成中…")
        val acc = StringBuilder()
        val sink = JniTokenSink(
            onPieceCb = { piece ->
                acc.append(piece)
                val n = count.incrementAndGet()
                if (n == 1 || n % 4 == 0) {
                    // Do not stream raw pieces to the bubble: ghost planning
                    // (ユーザーは… / 構成案) flashes before clean() can run.
                    ChatBus.setStatus(
                        if (ReplySanitizer.seemsLikePlanning(acc.toString())) {
                            "考えを飛ばしています… $n"
                        } else {
                            "生成中… $n"
                        },
                    )
                }
            },
            onStatusCb = { ChatBus.setStatus(it) },
        )
        val limit = gen.replyLimit(useReasoning)
        val err = LlamaBridge.generate(
            prompt,
            limit,
            gen.temperature,
            gen.topK,
            gen.topP,
            sink,
        )
        // Persist / return only the user-facing reply. Ghost planning must not
        // pollute history (Gemma 4 multi-turn rule: no thoughts in prior turns).
        val text = ReplySanitizer.clean(acc.toString())
        if (text.isNotBlank()) {
            onPiece(text)
        }
        if (err.isEmpty() && text.isNotBlank()) {
            store.add(conversationId, characterId, "assistant", text)
        }
        return ReplyResult(err, text)
    }
}
