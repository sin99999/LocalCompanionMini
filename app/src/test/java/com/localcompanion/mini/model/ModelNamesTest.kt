package com.localcompanion.mini.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelNamesTest {
    @Test
    fun accepts_normalAndUppercaseGguf() {
        assertEquals("model.gguf", ModelNames.validImportName("model.gguf"))
        assertEquals("Heretic-Q4.GGUF", ModelNames.validImportName("Heretic-Q4.GGUF"))
        assertEquals("with spaces.gguf", ModelNames.validImportName("with spaces.gguf"))
    }

    @Test
    fun stripsPathParts_keepsLeafOnly() {
        assertEquals("evil.gguf", ModelNames.validImportName("..\\..\\evil.gguf"))
        assertEquals("b.gguf", ModelNames.validImportName("a/../b.gguf"))
        assertEquals("deep.gguf", ModelNames.validImportName("/storage/emulated/0/Download/deep.gguf"))
    }

    @Test
    fun removesForbiddenChars() {
        assertEquals("badname.gguf", ModelNames.validImportName("bad:na*me?.gguf"))
    }

    @Test
    fun rejects_nonGgufAndEmpty() {
        assertNull(ModelNames.validImportName(null))
        assertNull(ModelNames.validImportName(""))
        assertNull(ModelNames.validImportName("model.bin"))
        assertNull(ModelNames.validImportName(".gguf"))
        assertNull(ModelNames.validImportName("..\\.gguf"))
        assertNull(ModelNames.validImportName("gguf"))
    }
}
