package com.rags.pace.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateFeedTest {
    @Test
    fun readsCodeNameAndNotes() {
        val info = UpdateFeed.parse("5\n3.1.0\nIn-app updates\n\nSecond line\n")
        assertEquals(5L, info!!.versionCode)
        assertEquals("3.1.0", info.versionName)
        assertEquals("In-app updates\n\nSecond line", info.notes)
    }

    @Test
    fun rejectsAnythingElse() {
        assertNull(UpdateFeed.parse("<html>Not Found</html>"))
        assertNull(UpdateFeed.parse("7"))
        assertNull(UpdateFeed.parse(""))
    }
}
