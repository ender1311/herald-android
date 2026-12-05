package com.herald.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Ask for push permission opens the app's notification settings only when the system prompt can't help. */
class ScreensPushTest {
    @Test
    fun opensSettingsOnlyWhenThePromptCantShow() {
        fun settings(sdk: Int, enabled: Boolean = false, granted: Boolean = false, asked: Boolean = false, rationale: Boolean = false) =
            needsNotificationSettings(sdk, enabled, granted, asked, rationale)
        assertEquals(false, settings(34, enabled = true, granted = true)) // already on
        assertEquals(true, settings(32)) // below 13 there is no prompt
        assertEquals(false, settings(34)) // never asked: prompt
        assertEquals(false, settings(34, asked = true, rationale = true)) // denied once: prompt again
        assertEquals(true, settings(34, asked = true)) // denied for good
        assertEquals(true, settings(34, granted = true)) // granted but switched off in settings
    }
}
