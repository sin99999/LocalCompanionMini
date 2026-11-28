package com.localcompanion.mini.chat

/** チャット本文の文字サイズ。単位は sp。画面のボタンや設定の説明には使わない。 */
object ChatFontScale {
    const val MIN_SP = 14
    const val MAX_SP = 24
    const val DEFAULT_SP = 18

    fun clamp(sp: Int): Int = sp.coerceIn(MIN_SP, MAX_SP)

    /** 行が重ならないよう、文字サイズの 1.5 倍を行の高さにする。 */
    fun lineHeightSp(sp: Int): Int {
        val size = clamp(sp)
        return (size * 3 + 1) / 2
    }
}
