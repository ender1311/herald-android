package com.herald.sdk

import com.herald.sdk.internal.MessageParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** In-app surveys: the `survey` message type decodes like iOS (SurveyTests.swift). */
class SurveyParserTest {
    private fun payload(survey: String) = """
        {"data":{"inAppMessages":[{"id":"m1","type":"survey","trigger":{"type":"session_start"},"reEligibility":{"mode":"once"},
        "content":{"header":null,"body":null,"imageUrl":null,"buttons":[],"html":null,"slideFrom":null,"dismissAfterSeconds":null,
        "survey":$survey}}]}}
    """.trimIndent()

    @Test
    fun decodesASurvey() {
        val json = """{"id":"camp1","key":"member_pulse","questions":[{"key":"nps","type":"nps","prompt":"Recommend us?"},
            {"key":"why","type":"multiple_choice","prompt":"Why?","choices":["Classes","Pool"]}],"thankYou":{"title":"Thanks!","body":null}}"""
        val message = MessageParser.parse(payload(json))!!.inAppMessages.single()
        assertEquals(InAppMessageType.SURVEY, message.type)
        val survey = message.content.survey!!
        assertEquals("camp1", survey.id)
        assertEquals(listOf(SurveyQuestionType.NPS, SurveyQuestionType.MULTIPLE_CHOICE), survey.questions.map { it.type })
        assertEquals(listOf("Classes", "Pool"), survey.questions[1].choices)
        assertEquals(SurveyThankYou("Thanks!", null), survey.thankYou)
        assertEquals("nps_feedback", survey.questions[0].feedbackId)
    }

    @Test
    fun dropsASurveyItCannotShow() {
        for (bad in listOf(
            """{"id":"c","key":"k","questions":[{"key":"q","type":"slider","prompt":"?"}]}""",
            """{"id":"c","key":"k","questions":[{"key":"q","type":"single_choice","prompt":"?","choices":["one"]}]}""",
            """{"id":"c","key":"k","questions":[]}""",
            "null",
        )) {
            assertTrue(bad, MessageParser.parse(payload(bad))!!.inAppMessages.isEmpty())
        }
    }
}
