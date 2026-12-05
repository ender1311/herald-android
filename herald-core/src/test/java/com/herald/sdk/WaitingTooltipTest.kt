package com.herald.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A tooltip waiting for its anchor never holds up other in-app messages (as iOS WaitingTooltipTests). */
class WaitingTooltipTest {
    private val h = CoreHarness()
    private val core = h.newCore()
    private val offered = mutableListOf<String>()
    private var anchorOnScreen = false

    private val messages = """
        {"data":{"syncedAt":"2026-12-05T00:00:00.000Z","contentCards":[],"inAppMessages":[
        {"id":"tip","type":"tooltip","priority":5,"trigger":{"type":"event","event":"home_opened"},"reEligibility":{"mode":"once"},
         "content":{"header":"Log it","body":null,"imageUrl":null,"buttons":[],"tooltip":{"anchor":"log-workout"}}},
        {"id":"modal","type":"modal","priority":1,"trigger":{"type":"event","event":"workout_completed"},"reEligibility":{"mode":"once"},
         "content":{"header":"Nice work","body":null,"imageUrl":null,"buttons":[]}}]}}
    """.trimIndent()

    @Test
    fun aWaitingTooltipDoesNotStopAModalAndShowsWhenItsAnchorArrives() {
        core.display = { m ->
            offered += m.id
            // The presenter refuses a tooltip whose anchor isn't on screen.
            if (m.type == InAppMessageType.TOOLTIP && !anchorOnScreen) false else { core.presentAccepted(m); true }
        }
        core.identify("u_1", emptyMap())
        core.onForeground() // session_start shows the fixture's msg_5
        core.engine.onScreen?.let(core::onInAppDismiss)
        offered.clear()
        h.clock.advance(60_000)
        assertTrue(core.debugLoadMessages(messages))

        core.track("home_opened", emptyMap())
        assertEquals(listOf("tip"), offered)
        assertEquals(setOf("tip"), core.waitingTooltipIds)

        // The higher-priority tooltip is still pending but skipped: the modal shows.
        h.clock.advance(60_000)
        core.track("workout_completed", emptyMap())
        assertEquals(listOf("tip", "modal"), offered)
        core.onInAppDismiss(core.engine.onScreen!!)
        assertEquals(listOf("tip", "modal"), offered) // closing the modal doesn't re-offer the waiting tooltip

        // registerAnchor calls showNext(): the tooltip is offered again and shows.
        anchorOnScreen = true
        core.showNext()
        assertEquals(listOf("tip", "modal", "tip"), offered)
        assertTrue(core.pendingIds.isEmpty())
    }
}
