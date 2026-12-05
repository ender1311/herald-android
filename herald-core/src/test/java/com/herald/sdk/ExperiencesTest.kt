package com.herald.sdk

import com.herald.sdk.internal.ExperienceVariant
import com.herald.sdk.internal.HttpResponse
import com.herald.sdk.internal.MessageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Experiences from the messages sync (`messages-experiences.json`), offline cache, and `experience_viewed` once per
 * session. iOS's ExperiencesTests asserts the same.
 */
class ExperiencesTest {
    @Test
    fun `decodes valid entries and skips malformed ones`() {
        val experiences = MessageParser.parse(fixture("messages-experiences.json"))!!.experiences!!
        assertEquals(listOf("onboarding_flow", "paywall_layout"), experiences.keys.sorted())
        assertEquals(
            ExperienceVariant("B", mapOf("steps" to 1, "skippable" to true, "title" to "Welcome")),
            experiences["onboarding_flow"],
        )
        assertEquals(emptyMap<String, Any?>(), experiences["paywall_layout"]!!.value)
        // A body without experiences (an older server, the TypeScript route) has none to apply.
        assertNull(MessageParser.parse(fixture("messages.json"))!!.experiences)
    }

    @Test
    fun `null before sync, then cached for offline and cleared on reset`() {
        val h = CoreHarness()
        // Like the server: an anonymous caller gets no running experiences.
        h.transport.messagesResponse = { request ->
            HttpResponse(200, emptyMap(), fixture(if ("userId=" in request.url) "messages-experiences.json" else "messages-empty.json"))
        }
        val core = h.newCore()
        assertNull(h.experiences.value["onboarding_flow"])
        core.identify("u_1", emptyMap())
        assertEquals("B", h.experiences.value["onboarding_flow"]?.variant)

        // Offline relaunch: the cached sync applies before any network.
        h.experiences.value = emptyMap()
        val relaunched = h.newCore()
        assertEquals(1, h.experiences.value["onboarding_flow"]?.value?.get("steps"))

        relaunched.reset()
        assertEquals(emptyMap<String, ExperienceVariant>(), h.experiences.value)
    }

    @Test
    fun `a body without experiences keeps the cached values and an explicit map replaces them`() {
        val h = CoreHarness()
        var body = "messages-experiences.json"
        h.transport.messagesResponse = { HttpResponse(200, emptyMap(), fixture(body)) }
        val core = h.newCore()
        core.syncMessages()
        body = "messages.json"
        core.syncMessages()
        assertEquals("B", h.experiences.value["onboarding_flow"]?.variant)
        // Kept across a relaunch too, though the cached body no longer has them.
        h.experiences.value = emptyMap()
        h.newCore()
        assertEquals("B", h.experiences.value["onboarding_flow"]?.variant)

        h.transport.messagesResponse = {
            HttpResponse(200, emptyMap(), """{"data":{"syncedAt":null,"contentCards":[],"inAppMessages":[],"experiences":{}}}""")
        }
        core.syncMessages()
        assertEquals(emptyMap<String, ExperienceVariant>(), h.experiences.value)
    }

    @Test
    fun `viewed once per session per key`() {
        val h = CoreHarness()
        val core = h.newCore()
        core.experienceViewed("onboarding_flow", "B")
        core.experienceViewed("onboarding_flow", "B")
        core.experienceViewed("paywall_layout", "A")
        h.clock.advance(31 * 60_000L) // past the session timeout: a new session
        core.experienceViewed("onboarding_flow", "B")
        core.flush()
        val events = h.transport.batches.flatMap { b -> (0 until b.getJSONArray("events").length()).map { b.getJSONArray("events").getJSONObject(it) } }
        val viewed = events.filter { it.optString("name") == "experience_viewed" }
        assertEquals(
            listOf("onboarding_flow" to "B", "paywall_layout" to "A", "onboarding_flow" to "B"),
            viewed.map { it.getJSONObject("properties").let { p -> p.getString("key") to p.getString("variant") } },
        )
        assertEquals(listOf("track", "track", "track"), viewed.map { it.getString("type") })
    }
}
