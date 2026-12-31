package org.graphdesk.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class JournalTitleKeyTest {
    @Test
    fun titleKeyNormalizesUnicodeCaseAndWhitespace() {
        assertEquals(journalTitleKey("Caf\u00e9"), journalTitleKey("  Cafe\u0301  "))
        assertEquals(journalTitleKey("دفتر"), journalTitleKey("  دفتر "))
        assertEquals(journalTitleKey("My Page"), journalTitleKey("my page"))
        assertNotEquals(journalTitleKey("My Page"), journalTitleKey("My Other Page"))
    }
}
