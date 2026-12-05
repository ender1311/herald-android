package com.herald.sdk

import com.herald.sdk.internal.HttpResponse
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class PreferencesTest {
    private val h = CoreHarness()
    private val core = h.newCore()

    @Test
    fun needsAUser() {
        try {
            core.preferences(null)
            fail("expected NotIdentified")
        } catch (e: HeraldPreferencesException.NotIdentified) {
            // expected
        }
    }

    @Test
    fun getsAndSetsTheSignedInPersonsPreferences() {
        val body = """{"data":{"categories":[{"key":"promotions","name":"Deals","description":null}],"channels":["push","email"],"optOuts":[{"category":"promotions","channel":"*"}]}}"""
        h.transport.messagesResponse = { HttpResponse(200, emptyMap(), body) }
        core.identify("u_1", emptyMap())

        val prefs = HeraldPreferences.parse(core.preferences(null))
        assertEquals(listOf(HeraldPreferences.Category("promotions", "Deals", null)), prefs.categories)
        assertEquals(listOf("push", "email"), prefs.channels)
        assertFalse(prefs.isEnabled("promotions", "push"))
        assertTrue(prefs.isEnabled("engagement", "push"))
        val get = h.transport.requests.last()
        assertEquals("GET", get.method)
        assertEquals("https://herald.test/api/v1/sdk/preferences?userId=u_1", get.url)
        assertEquals("pk_test", get.headers["x-herald-app-key"])

        core.preferences(HeraldPreferences.OptOut("promotions", "push"), enabled = true)
        val put = h.transport.requests.last()
        assertEquals("PUT", put.method)
        val sent = JSONObject(put.body!!)
        assertEquals("u_1", sent.getString("userId"))
        val item = sent.getJSONArray("preferences").getJSONObject(0)
        assertEquals(listOf("promotions", "push", true), listOf(item.getString("category"), item.getString("channel"), item.getBoolean("enabled")))

        h.transport.messagesResponse = { HttpResponse(400, emptyMap(), """{"error":"Unknown channel: fax"}""") }
        try {
            core.preferences(HeraldPreferences.OptOut("promotions", "fax"), enabled = false)
            fail("expected Http(400)")
        } catch (e: HeraldPreferencesException.Http) {
            assertEquals(400, e.status)
        }
    }
}
