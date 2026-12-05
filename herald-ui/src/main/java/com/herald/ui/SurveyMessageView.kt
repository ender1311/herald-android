package com.herald.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.android.play.core.review.ReviewManagerFactory
import com.herald.sdk.Herald
import com.herald.sdk.InAppMessage
import com.herald.sdk.SurveyQuestion
import com.herald.sdk.SurveyQuestionType

/** `{app}` in a survey prompt becomes the app's label. */
internal fun withAppName(prompt: String, appName: String) = prompt.replace("{app}", appName)

private fun appName(context: Context): String {
    val info: ApplicationInfo = context.applicationInfo
    return context.packageManager.getApplicationLabel(info).toString()
}

/** A five-point star, filled or outlined (Material's core icons have no outlined star), like iOS's star / star.fill. */
@Composable
private fun StarShape(filled: Boolean, color: Color) {
    Canvas(Modifier.size(26.dp)) {
        val r = size.minDimension / 2
        val path = Path()
        for (i in 0 until 10) {
            val radius = if (i % 2 == 0) r else r * 0.45f
            val a = Math.toRadians(-90.0 + i * 36.0)
            val x = center.x + radius * cos(a).toFloat()
            val y = center.y + radius * sin(a).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color, style = if (filled) Fill else Stroke(width = 2.dp.toPx()))
    }
}

/** Opens Google Play's in-app review prompt; Play decides whether it shows. */
private fun requestReview(activity: Activity) {
    val manager = ReviewManagerFactory.create(activity)
    manager.requestReviewFlow().addOnCompleteListener { task ->
        if (task.isSuccessful) manager.launchReviewFlow(activity, task.result)
    }
}

/**
 * A survey in a centered card over a scrim, as on iOS: one question at a time with Next (Submit on the last), then
 * the thank-you screen when the survey has one. Each answer is sent as it is given ([Herald.logSurveyAnswer]). An app
 * rating asks "Yes / Not really": Yes opens Google Play's review prompt, Not really asks for feedback. The close
 * button, the scrim and back dismiss.
 */
@Composable
fun SurveyMessageView(message: InAppMessage, actions: InAppMessageActions, theme: HeraldTheme) {
    val survey = message.content.survey ?: return
    val colors = messageColors(message.style, theme)
    val context = LocalContext.current
    var index by remember { mutableIntStateOf(0) }
    var number by remember { mutableStateOf<Int?>(null) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var text by remember { mutableStateOf("") }
    var askingFeedback by remember { mutableStateOf(false) }
    var thanking by remember { mutableStateOf(false) }

    fun finish() {
        if (survey.thankYou != null) thanking = true else actions.dismiss()
    }

    fun answer(q: SurveyQuestion, value: Any, advance: Boolean = true) {
        Herald.logSurveyAnswer(message, q.key, value)
        actions.clicked(q.key)
        if (!advance) return
        if (index == survey.questions.lastIndex) {
            finish()
        } else {
            index += 1
            number = null
            picked = emptySet()
            text = ""
        }
    }

    @Composable
    fun Primary(label: String, enabled: Boolean = true, onClick: () -> Unit) {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            shape = RoundedCornerShape(colors.cornerRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.button,
                contentColor = colors.buttonText,
                // Disabled: the fill at 40% with the label in the card's text color at 60%, at least 3:1 in light and
                // dark (as on iOS).
                disabledContainerColor = colors.button.copy(alpha = 0.4f),
                disabledContentColor = colors.text.copy(alpha = 0.6f),
            ),
        ) { Text(label, style = theme.typography.button) }
    }

    @Composable
    fun Choice(
        label: String,
        selected: Boolean,
        modifier: Modifier = Modifier,
        center: Boolean = false,
        multiple: Boolean = false,
        textStyle: TextStyle = theme.typography.body,
        onClick: () -> Unit,
    ) {
        val shape = RoundedCornerShape(8.dp)
        // Multiple choice reads as checkboxes, everything else as radio buttons (TalkBack).
        val pick = if (multiple) {
            Modifier.toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() })
        } else {
            Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
        }
        Box(
            modifier
                .heightIn(min = 48.dp)
                .clip(shape)
                .background(if (selected) colors.button else colors.background)
                .border(1.dp, if (selected) colors.button else colors.text.copy(alpha = 0.3f), shape)
                .then(pick)
                .padding(horizontal = if (center) 2.dp else 12.dp, vertical = 12.dp),
            contentAlignment = if (center) Alignment.Center else Alignment.CenterStart,
        ) {
            // NPS numbers stay on one line; options wrap.
            Text(
                label,
                style = textStyle,
                color = if (selected) colors.buttonText else colors.text,
                maxLines = if (center) 1 else Int.MAX_VALUE,
                softWrap = !center,
            )
        }
    }

    @Composable
    fun TextBox(label: String) {
        BasicTextField(
            value = text,
            onValueChange = { text = it },
            textStyle = theme.typography.body.copy(color = colors.text),
            cursorBrush = SolidColor(colors.text),
            minLines = 3,
            maxLines = 6,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.text.copy(alpha = 0.06f))
                .padding(10.dp)
                .semantics { contentDescription = label },
        )
    }

    val appName = appName(context)
    val thanks = survey.thankYou
    val q = survey.questions[index]
    val last = index == survey.questions.lastIndex
    val next = stringResource(if (last) R.string.herald_survey_submit else R.string.herald_survey_next)
    val feedback = stringResource(R.string.herald_survey_feedback)
    val prompt = if (askingFeedback) feedback else withAppName(q.prompt, appName)
    // A polite live region: TalkBack reads each new question as it appears, like iOS's screenChanged.
    val heading = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite }
    val pad = theme.spacing * 1.5f

    Box(
        Modifier
            .fillMaxSize()
            .background(theme.colors().scrim)
            .pointerInput(Unit) { detectTapGestures { actions.dismiss() } }
            .safeDrawingPadding()
            .padding(pad),
        contentAlignment = Alignment.Center,
    ) {
        // The progress label shares the close button's row; the answers scroll at large text sizes while the header
        // and the primary button stay put inside the card.
        Column(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(colors.cornerRadius))
                .background(colors.background)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Row(Modifier.fillMaxWidth().padding(start = pad, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (!thanking && survey.questions.size > 1) {
                        Text(stringResource(R.string.herald_survey_progress, index + 1, survey.questions.size), style = theme.typography.caption, color = colors.text)
                    }
                }
                CloseButton(colors.text, actions)
            }
            val scroll = rememberScrollState()
            Box(Modifier.weight(1f, fill = false)) {
                Column(
                    Modifier.verticalScroll(scroll).padding(start = pad, end = pad, bottom = theme.spacing),
                    verticalArrangement = Arrangement.spacedBy(theme.spacing),
                ) {
                    if (thanking && thanks != null) {
                        Text(withAppName(thanks.title, appName), style = theme.typography.title, color = colors.text, modifier = heading)
                        thanks.body?.let { Text(withAppName(it, appName), style = theme.typography.body, color = colors.text) }
                        return@Column
                    }
                    Text(prompt, style = theme.typography.title, color = colors.text, modifier = heading)
                    when (q.type) {
                        SurveyQuestionType.NPS -> {
                            // 0-5, then 6-10 centered under it; every cell the same width.
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val gap = 6.dp
                                val cell = (maxWidth - gap * 5) / 6
                                val big = LocalDensity.current.fontScale > 1.3f
                                val style = if (big) theme.typography.body.copy(fontSize = theme.typography.body.fontSize * 0.7f) else theme.typography.body
                                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                                    for (row in listOf(0..5, 6..10)) {
                                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)) {
                                            for (n in row) Choice("$n", number == n, Modifier.width(cell).fillMaxHeight(), center = true, textStyle = style) { number = n }
                                        }
                                    }
                                }
                            }
                            val notLikely = stringResource(R.string.herald_survey_not_likely)
                            val veryLikely = stringResource(R.string.herald_survey_very_likely)
                            if (LocalDensity.current.fontScale > 1.3f) {
                                // Stacked (left, then right aligned) at large text sizes, like iOS.
                                Column(Modifier.fillMaxWidth()) {
                                    Text(notLikely, style = theme.typography.caption, color = colors.text)
                                    Text(veryLikely, style = theme.typography.caption, color = colors.text, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(notLikely, style = theme.typography.caption, color = colors.text)
                                    Text(veryLikely, style = theme.typography.caption, color = colors.text, textAlign = TextAlign.End)
                                }
                            }
                        }
                        SurveyQuestionType.RATING -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                for (n in 1..5) {
                                    val label = pluralStringResource(R.plurals.herald_survey_stars, n, n)
                                    Box(
                                        Modifier.size(48.dp).selectable(selected = number == n, role = Role.RadioButton) { number = n }.semantics { contentDescription = label },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        // Outlined when unselected, as on iOS.
                                        StarShape(filled = n <= (number ?: 0), color = colors.button)
                                    }
                                }
                            }
                        }
                        SurveyQuestionType.SINGLE_CHOICE, SurveyQuestionType.MULTIPLE_CHOICE -> {
                            for (c in q.choices) {
                                Choice(withAppName(c, appName), c in picked, Modifier.fillMaxWidth(), multiple = q.type == SurveyQuestionType.MULTIPLE_CHOICE) {
                                    picked = when {
                                        q.type == SurveyQuestionType.SINGLE_CHOICE -> setOf(c)
                                        c in picked -> picked - c
                                        else -> picked + c
                                    }
                                }
                            }
                        }
                        SurveyQuestionType.TEXT -> TextBox(prompt)
                        SurveyQuestionType.APP_RATING -> if (askingFeedback) TextBox(feedback)
                    }
                }
                // A fade at the bottom while more content is below.
                if (scroll.canScrollForward) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(24.dp)
                            .background(Brush.verticalGradient(listOf(colors.background.copy(alpha = 0f), colors.background))),
                    )
                }
            }
            Column(Modifier.padding(start = pad, end = pad, top = 12.dp, bottom = pad), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (thanking && thanks != null) {
                    Primary(stringResource(R.string.herald_survey_done)) { actions.dismiss() }
                    return@Column
                }
                when (q.type) {
                    SurveyQuestionType.NPS, SurveyQuestionType.RATING -> Primary(next, enabled = number != null) { answer(q, number ?: 0) }
                    SurveyQuestionType.SINGLE_CHOICE, SurveyQuestionType.MULTIPLE_CHOICE -> Primary(next, enabled = picked.isNotEmpty()) {
                        // Multiple choice keeps the author's order.
                        val chosen = q.choices.filter { it in picked }
                        answer(q, if (q.type == SurveyQuestionType.SINGLE_CHOICE) chosen.first() else chosen)
                    }
                    SurveyQuestionType.TEXT -> Primary(next, enabled = text.isNotBlank()) { answer(q, text.trim()) }
                    SurveyQuestionType.APP_RATING -> if (askingFeedback) {
                        Primary(stringResource(R.string.herald_survey_send), enabled = text.isNotBlank()) {
                            Herald.logSurveyAnswer(message, q.feedbackId, text.trim())
                            finish()
                        }
                    } else {
                        Primary(stringResource(R.string.herald_survey_yes)) {
                            answer(q, "yes", advance = false)
                            (context as? Activity)?.let(::requestReview)
                            finish()
                        }
                        TextButton(onClick = { answer(q, "no", advance = false); askingFeedback = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.herald_survey_not_really), style = theme.typography.button, color = colors.text, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}
