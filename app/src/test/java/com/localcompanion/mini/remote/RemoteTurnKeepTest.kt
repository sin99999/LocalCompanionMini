package com.localcompanion.mini.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteTurnKeepTest {
    @Test
    fun keepsArrivedTextAfterStopOrFailure() {
        assertEquals("途中まで", textToKeepAfterRemoteTurn("  途中まで  "))
        assertEquals("最後まで", textToKeepAfterRemoteTurn("最後まで"))
    }

    @Test
    fun dropsABlankReply() {
        assertNull(textToKeepAfterRemoteTurn(""))
        assertNull(textToKeepAfterRemoteTurn("   "))
    }
}
