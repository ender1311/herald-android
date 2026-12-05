package com.herald.sdk.internal

import com.herald.sdk.Banner
import com.herald.sdk.ButtonAction
import com.herald.sdk.ButtonActionType
import com.herald.sdk.ContentCard
import com.herald.sdk.ContentCardType
import com.herald.sdk.FilterOperator
import com.herald.sdk.InAppButton
import com.herald.sdk.InAppContent
import com.herald.sdk.InAppMessage
import com.herald.sdk.InAppMessageType
import com.herald.sdk.InAppStyle
import com.herald.sdk.InAppScreens
import com.herald.sdk.InAppSurvey
import com.herald.sdk.ScreensAction
import com.herald.sdk.ScreensButton
import com.herald.sdk.ScreensPage
import com.herald.sdk.InAppTrigger
import com.herald.sdk.MediaCredit
import com.herald.sdk.PropertyFilter
import com.herald.sdk.ReEligibility
import com.herald.sdk.ReEligibilityMode
import com.herald.sdk.SurveyQuestion
import com.herald.sdk.SurveyQuestionType
import com.herald.sdk.SurveyThankYou
import com.herald.sdk.TriggerType
import org.json.JSONArray
import org.json.JSONObject

internal data class MessagesPayload(
    val contentCards: List<ContentCard>,
    val inAppMessages: List<InAppMessage>,
    val banners: List<Banner> = emptyList(),
    /**
     * Experience key → the person's variant; a malformed entry is skipped. Null when the body has no `experiences`
     * (an older server or the TypeScript route): the cached values stay.
     */
    val experiences: Map<String, ExperienceVariant>? = null,
)

/** One experience as the server assigned it: `{ "variant": "B", "value": { … } }`. */
internal data class ExperienceVariant(val variant: String, val value: Map<String, Any?>)

/** Decodes `GET /api/v1/sdk/messages`. Malformed or unknown items are skipped, never fatal. */
internal object MessageParser {

    /** Parses the full response body (`{ "data": { ... } }`); null when the envelope itself is unusable. */
    fun parse(body: String): MessagesPayload? {
        val data = runCatching { JSONObject(body).obj("data") }.getOrNull() ?: return null
        return MessagesPayload(
            contentCards = parseEach(data.arr("contentCards"), ::parseCard),
            inAppMessages = parseEach(data.arr("inAppMessages"), ::parseInApp),
            banners = parseEach(data.arr("banners"), ::parseBanner),
            experiences = data.obj("experiences")?.let(::parseExperiences),
        )
    }

    fun parseExperiences(o: JSONObject): Map<String, ExperienceVariant> =
        o.keys().asSequence().mapNotNull { key ->
            val entry = o.optJSONObject(key)
            val variant = entry?.str("variant")
            val value = entry?.obj("value")
            if (variant == null || value == null) {
                HeraldLog.warn("Skipping malformed experience $key")
                null
            } else {
                key to ExperienceVariant(variant, value.toMap())
            }
        }.toMap()

    private fun <T> parseEach(array: JSONArray?, parse: (JSONObject) -> T?): List<T> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i)
            val parsed = item?.let { runCatching { parse(it) }.getOrNull() }
            if (parsed == null) HeraldLog.warn("Skipping malformed message at index $i: ${item?.opt("id")}")
            parsed
        }
    }

    private inline fun <reified E : Enum<E>> enumOf(wire: String?, value: (E) -> String): E? =
        enumValues<E>().firstOrNull { value(it) == wire }

    /** `id` and `placement` are required; every other field falls back to null. */
    fun parseBanner(o: JSONObject): Banner? {
        return Banner(
            id = o.str("id") ?: return null,
            placement = o.str("placement") ?: return null,
            title = o.str("title"),
            body = o.str("body"),
            imageUrl = o.str("imageUrl"),
            cta = o.str("cta"),
            url = o.str("url"),
            expiresAt = parseIso(o.str("expiresAt")),
            decisionId = o.str("decisionId"),
        )
    }

    fun parseCard(o: JSONObject): ContentCard? {
        val id = o.str("id") ?: return null
        val type = enumOf<ContentCardType>(o.str("type")) { it.wire } ?: return null
        return ContentCard(
            id = id,
            type = type,
            title = o.str("title"),
            body = o.str("body"),
            imageUrl = o.str("imageUrl"),
            cta = o.str("cta"),
            url = o.str("url"),
            extras = o.obj("extras")?.toMap() ?: emptyMap(),
            pinned = o.bool("pinned") ?: false,
            dismissible = o.bool("dismissible") ?: true,
            categories = o.arr("categories")?.let { a -> (0 until a.length()).mapNotNull { a.opt(it) as? String } } ?: emptyList(),
            createdAt = parseIso(o.str("createdAt")) ?: return null,
            expiresAt = parseIso(o.str("expiresAt")),
            viewed = o.bool("viewed") ?: false,
            clicked = o.bool("clicked") ?: false,
            dismissed = o.bool("dismissed") ?: false,
            decisionId = o.str("decisionId"),
            videoUrl = o.str("videoUrl"),
            videoPosterUrl = o.str("videoPosterUrl"),
            videoAutoplay = o.bool("videoAutoplay") ?: false,
            credit = o.obj("credit")?.let(::parseCredit),
        )
    }

    /** A credit without a name is dropped. */
    private fun parseCredit(c: JSONObject): MediaCredit? {
        val name = c.str("name")?.takeIf { it.isNotEmpty() } ?: return null
        return MediaCredit(name, c.str("profileUrl"), c.str("sourceUrl"))
    }

    fun parseInApp(o: JSONObject): InAppMessage? {
        val id = o.str("id") ?: return null
        val type = enumOf<InAppMessageType>(o.str("type")) { it.wire } ?: return null
        val trigger = o.obj("trigger")?.let(::parseTrigger) ?: return null
        val re = o.obj("reEligibility")
        val mode = enumOf<ReEligibilityMode>(re?.str("mode")) { it.wire } ?: return null
        val hours = re?.num("hours")?.toDouble()
        if (mode == ReEligibilityMode.AFTER_HOURS && hours == null) return null
        val c = o.obj("content") ?: return null
        val content = InAppContent(
            header = c.str("header"),
            body = c.str("body"),
            imageUrl = c.str("imageUrl"),
            buttons = c.arr("buttons")?.let { a -> (0 until a.length()).map { parseButton(a.getJSONObject(it)) ?: return null } } ?: emptyList(),
            html = c.str("html"),
            slideFrom = c.str("slideFrom"),
            dismissAfterSeconds = c.num("dismissAfterSeconds")?.toDouble(),
            videoUrl = c.str("videoUrl"),
            videoPosterUrl = c.str("videoPosterUrl"),
            credit = c.obj("credit")?.let(::parseCredit),
            survey = c.obj("survey")?.let(::parseSurvey),
            screens = c.obj("screens")?.let(::parseScreens),
            tooltipAnchor = c.obj("tooltip")?.str("anchor")?.takeIf { it.isNotEmpty() },
        )
        if (type == InAppMessageType.HTML && content.html == null) return null
        if (type == InAppMessageType.SURVEY && content.survey == null) return null
        if (type == InAppMessageType.SCREENS && content.screens == null) return null
        if (type == InAppMessageType.TOOLTIP && content.tooltipAnchor == null) return null
        val s = o.obj("style") ?: JSONObject()
        return InAppMessage(
            id = id,
            type = type,
            priority = o.num("priority")?.toInt() ?: 0,
            trigger = trigger,
            reEligibility = ReEligibility(mode, hours),
            expiresAt = parseIso(o.str("expiresAt")),
            content = content,
            style = InAppStyle(
                backgroundColor = s.str("backgroundColor"),
                textColor = s.str("textColor"),
                buttonColor = s.str("buttonColor"),
                buttonTextColor = s.str("buttonTextColor"),
                cornerRadius = s.num("cornerRadius")?.toDouble(),
            ),
            decisionId = o.str("decisionId"),
        )
    }

    /** Strict, as on iOS: an unknown question type or a choice question without 2 choices voids the survey. */
    private fun parseSurvey(s: JSONObject): InAppSurvey? {
        val list = s.arr("questions") ?: return null
        val questions = (0 until list.length()).map { i ->
            val q = list.optJSONObject(i) ?: return null
            val type = enumOf<SurveyQuestionType>(q.str("type")) { it.wire } ?: return null
            val choices = q.arr("choices")?.let { a -> (0 until a.length()).map { a.opt(it) as? String ?: return null } } ?: emptyList()
            val choice = type == SurveyQuestionType.SINGLE_CHOICE || type == SurveyQuestionType.MULTIPLE_CHOICE
            if (choice && choices.size < 2) return null
            SurveyQuestion(key = q.str("key") ?: return null, type = type, prompt = q.str("prompt") ?: return null, choices = choices)
        }
        if (questions.isEmpty()) return null
        val thanks = s.obj("thankYou")?.let { t -> t.str("title")?.let { SurveyThankYou(it, t.str("body")) } }
        return InAppSurvey(id = s.str("id") ?: return null, key = s.str("key") ?: return null, questions = questions, thankYou = thanks)
    }

    /** Strict, as on iOS: an unknown button action, a deep link button without a URL or no pages voids the screens. */
    private fun parseScreens(s: JSONObject): InAppScreens? {
        val list = s.arr("pages") ?: return null
        val pages = (0 until list.length()).map { i ->
            val p = list.optJSONObject(i) ?: return null
            val buttons = p.arr("buttons")?.let { a ->
                (0 until a.length()).map { j ->
                    val b = a.optJSONObject(j) ?: return null
                    val action = b.obj("action") ?: return null
                    val type = enumOf<ScreensAction>(action.str("type")) { it.wire } ?: return null
                    val url = action.str("value")
                    if (type == ScreensAction.DEEPLINK && url == null) return null
                    ScreensButton(id = b.str("id") ?: return null, text = b.str("text") ?: return null, action = type, url = url)
                }
            } ?: emptyList()
            ScreensPage(imageUrl = p.str("imageUrl"), title = p.str("title") ?: return null, body = p.str("body"), buttons = buttons)
        }
        if (pages.isEmpty()) return null
        return InAppScreens(id = s.str("id") ?: return null, pages = pages, skippable = s.bool("skippable") ?: false)
    }

    private fun parseTrigger(t: JSONObject): InAppTrigger? {
        val type = enumOf<TriggerType>(t.str("type")) { it.wire } ?: return null
        val event = t.str("event")
        if (type == TriggerType.EVENT && event == null) return null
        // An unknown operator voids the message rather than matching too broadly.
        val filters = t.arr("propertyFilters")?.let { a ->
            (0 until a.length()).map { i ->
                val f = a.getJSONObject(i)
                PropertyFilter(
                    key = f.str("key") ?: return null,
                    op = enumOf<FilterOperator>(f.str("op")) { it.wire } ?: return null,
                    value = fromJsonValue(f.opt("value")),
                )
            }
        } ?: emptyList()
        return InAppTrigger(type, event, filters)
    }

    private fun parseButton(b: JSONObject): InAppButton? {
        val action = b.obj("action")
        return InAppButton(
            id = b.str("id") ?: return null,
            text = b.str("text") ?: return null,
            action = ButtonAction(
                type = enumOf<ButtonActionType>(action?.str("type")) { it.wire } ?: ButtonActionType.CLOSE,
                value = action?.str("value"),
            ),
        )
    }
}
