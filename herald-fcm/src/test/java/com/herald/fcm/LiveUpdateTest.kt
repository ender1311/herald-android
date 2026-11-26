package com.herald.fcm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveUpdateTest {
    private val start = mapOf(
        "herald_type" to "live_update",
        "action" to "start",
        "campaign_id" to "c1",
        "title" to "Plan",
        "body" to "Day 3",
        "progress" to "0.4",
        "ends_at" to "1795201200",
        "deeplink" to "app://plan",
    )

    @Test
    fun readsTheServerPayload() {
        assertEquals(
            LiveUpdate("start", "c1", "Plan", "Day 3", 0.4f, 1_795_201_200_000L, "app://plan"),
            LiveUpdate.fromData(start),
        )
    }

    @Test
    fun countdownAndEndCarryOnlyWhatTheyNeed() {
        val countdown = LiveUpdate.fromData(start - "progress")!!
        assertNull(countdown.progress)
        assertEquals(
            LiveUpdate("end", "c1", null, null, null, null, null),
            LiveUpdate.fromData(mapOf("herald_type" to "live_update", "action" to "end", "campaign_id" to "c1")),
        )
    }

    @Test
    fun progressIsClampedAndBadMessagesAreIgnored() {
        assertEquals(1f, LiveUpdate.fromData(start + ("progress" to "1.5"))!!.progress)
        assertNull(LiveUpdate.fromData(start + ("action" to "pause")))
        assertNull(LiveUpdate.fromData(start - "campaign_id"))
        assertNull(LiveUpdate.fromData(start - "herald_type"))
        // A normal Herald push is not a Live Update.
        assertNull(LiveUpdate.fromData(mapOf("nexus_decision_id" to "d1", "title" to "Hi")))
    }
}
