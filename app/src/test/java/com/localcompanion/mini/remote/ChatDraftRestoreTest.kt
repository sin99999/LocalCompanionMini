package com.localcompanion.mini.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatDraftRestoreTest {
    @Test
    fun restoresAfterConnectFailureOrEmptyReply() {
        assertTrue(shouldRestoreDraft(stopped = false, failed = true, keepArrived = false))
        assertTrue(shouldRestoreDraft(stopped = false, failed = true, keepArrived = true))
        assertTrue(shouldRestoreDraft(stopped = false, failed = false, keepArrived = false))
    }

    @Test
    fun keepsTheDraftClearedAfterStopOrAFinishedReply() {
        assertFalse(shouldRestoreDraft(stopped = true, failed = true, keepArrived = false))
        assertFalse(shouldRestoreDraft(stopped = false, failed = false, keepArrived = true))
    }
}
