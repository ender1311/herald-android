package com.herald.sdk

import com.herald.sdk.internal.MessageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Onboarding screens and tooltips decode like iOS (OnboardingScreensTests.swift). */
class OnboardingScreensParserTest {
    private fun payload(type: String, extra: String) = """
        {"data":{"inAppMessages":[{"id":"m1","type":"$type","trigger":{"type":"session_start"},"reEligibility":{"mode":"once"},
        "content":{"header":"Log it","body":"Tap here","imageUrl":null,"buttons":[],"html":null,"slideFrom":null,"dismissAfterSeconds":null,
        $extra}}]}}
    """.trimIndent()

    @Test
    fun decodesScreens() {
        val json = """"screens":{"id":"camp1","skippable":true,"pages":[
            {"imageUrl":"https://cdn.example.com/a.png","title":"Welcome","body":null,"buttons":[{"id":"page_1_button_1","text":"Next","action":{"type":"next","value":null}}]},
            {"imageUrl":null,"title":"Plans","body":"Pick one","buttons":[{"id":"page_2_button_1","text":"Allow","action":{"type":"push_permission","value":null}},
            {"id":"page_2_button_2","text":"See plans","action":{"type":"deeplink","value":"myapp://plans"}}]}]}"""
        val message = MessageParser.parse(payload("screens", json))!!.inAppMessages.single()
        assertEquals(InAppMessageType.SCREENS, message.type)
        val screens = message.content.screens!!
        assertEquals("camp1", screens.id)
        assertTrue(screens.skippable)
        assertEquals(listOf("Welcome", "Plans"), screens.pages.map { it.title })
        assertEquals("https://cdn.example.com/a.png", screens.pages[0].imageUrl)
        assertEquals(listOf(ScreensAction.PUSH_PERMISSION, ScreensAction.DEEPLINK), screens.pages[1].buttons.map { it.action })
        assertEquals("myapp://plans", screens.pages[1].buttons[1].url)
    }

    @Test
    fun dropsScreensAndTooltipsItCannotShow() {
        for (bad in listOf(
            """"screens":{"id":"c","pages":[]}""",
            """"screens":{"id":"c","pages":[{"title":"T","buttons":[{"id":"b","text":"Go","action":{"type":"jump","value":null}}]}]}""",
            """"screens":{"id":"c","pages":[{"title":"T","buttons":[{"id":"b","text":"Go","action":{"type":"deeplink","value":null}}]}]}""",
            """"screens":null""",
        )) {
            assertTrue(bad, MessageParser.parse(payload("screens", bad))!!.inAppMessages.isEmpty())
        }
        assertTrue(MessageParser.parse(payload("tooltip", """"tooltip":{"anchor":""}"""))!!.inAppMessages.isEmpty())
    }

    @Test
    fun decodesATooltip() {
        val message = MessageParser.parse(payload("tooltip", """"tooltip":{"anchor":"log-workout"}"""))!!.inAppMessages.single()
        assertEquals(InAppMessageType.TOOLTIP, message.type)
        assertEquals("log-workout", message.content.tooltipAnchor)
        assertEquals("Log it", message.content.header)
    }
}
