package com.herald.sdk

import com.herald.sdk.internal.MessageParser
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Banners (SDK 0.7.0): decoding, publishing, interactions and the 30-minute refresh. Same cases as iOS `BannerTests`. */
class BannerTest {
    private val h = CoreHarness()
    private val core = h.newCore()

    private fun interactions(): List<JSONObject> = h.transport.batches.flatMap { b ->
        val a = b.getJSONArray("events")
        (0 until a.length()).map { a.getJSONObject(it) }
    }.filter { it.getString("type") == "interaction" }

    @Test
    fun decodesBannersAndSkipsOneWithoutAPlacement() {
        val banners = MessageParser.parse(fixture("messages.json"))!!.banners
        assertEquals(listOf("msg_b1", "msg_b2"), banners.map { it.id })
        val first = banners.first()
        assertEquals("home_top", first.placement)
        assertEquals("Spring sale", first.title)
        assertEquals("Shop", first.cta)
        assertEquals("lumen://plus", first.url)
        assertEquals("dec_3", first.decisionId)
        assertNull(banners[1].title)
        assertEquals(java.time.Instant.parse("2026-12-01T00:00:00.000Z").toEpochMilli(), banners[1].expiresAt)
    }

    @Test
    fun aResponseWithoutBannersHasNone() {
        assertEquals(emptyList<Banner>(), MessageParser.parse(fixture("messages-empty.json"))!!.banners)
    }

    @Test
    fun publishesUnexpiredBannersAndNoneWhileDisabled() {
        core.debugLoadMessages(fixture("messages.json"))
        assertEquals(listOf("msg_b1", "msg_b2"), h.banners.value.map { it.id })
        h.clock.now = java.time.Instant.parse("2026-12-02T00:00:00.000Z").toEpochMilli()
        core.refreshCards() // any publish re-filters
        assertEquals(listOf("msg_b1"), h.banners.value.map { it.id }) // msg_b2 expired
        core.setEnabled(false)
        assertEquals(emptyList<Banner>(), h.banners.value)
    }

    @Test
    fun impressionOncePerSessionAndEveryClick() {
        core.debugLoadMessages(fixture("messages.json"))
        val banner = h.banners.value.first()
        core.logBannerImpression(banner)
        core.logBannerImpression(banner)
        core.logBannerClick(banner)
        core.logBannerClick(banner)
        core.flush()
        val sent = interactions()
        assertEquals(listOf("impression", "click", "click"), sent.map { it.getString("action") })
        for (event in sent) {
            assertEquals("banner", event.getString("kind"))
            assertEquals("msg_b1", event.getString("messageId"))
            assertEquals("dec_3", event.getString("decisionId"))
        }
    }

    @Test
    fun aRejectedImpressionIsNotRememberedAsSeen() {
        core.debugLoadMessages(fixture("messages.json"))
        val bad = h.banners.value.first().copy(id = "b_bad", decisionId = "d".repeat(201))
        core.logBannerImpression(bad)
        core.flush()
        assertEquals(emptyList<JSONObject>(), interactions())
        val seen = JSONObject(java.io.File(h.dir, com.herald.sdk.internal.StateStore.FILE_NAME).readText()).getJSONArray("impressedCardIds")
        assertEquals(false, (0 until seen.length()).any { seen.getString(it) == "b_bad" })
    }

    @Test
    fun syncsAgainAfterThirtyMinutesInTheForeground() {
        core.syncMessages()
        assertEquals(1, h.transport.gets.size)
        h.clock.advance(29 * 60_000)
        core.syncIfStale()
        assertEquals(1, h.transport.gets.size)
        h.clock.advance(60_000)
        core.syncIfStale()
        assertEquals(2, h.transport.gets.size)
    }
}
