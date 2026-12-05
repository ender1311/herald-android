package com.herald.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
                disabledContainerColor = colors.button.copy(alpha = 0.5f),
                disabledContentColor = colors.buttonText.copy(alpha = 0.7f),
            ),
        ) { Text(label, style = theme.typography.button) }
    }

    @Composable
    fun Choice(label: String, selected: Boolean, modifier: Modifier = Modifier, center: Boolean = false, multiple: Boolean = false, onClick: () -> Unit) {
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
                .padding(horizontal = 12.dp),
            contentAlignment = if (center) Alignment.Center else Alignment.CenterStart,
        ) {
            Text(label, style = theme.typography.body, color = if (selected) colors.buttonText else colors.text)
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

    Box(
        Modifier
            .fillMaxSize()
            .background(theme.colors().scrim)
            .pointerInput(Unit) { detectTapGestures { actions.dismiss() } }
            .safeDrawingPadding()
            .padding(theme.spacing * 1.5f),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(colors.cornerRadius))
                .background(colors.background)
                .pointerInput(Unit) { detectTapGestures { } },
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(theme.spacing * 1.5f).padding(top = 32.dp),
                verticalArrangement = Arrangement.spacedBy(theme.spacing),
            ) {
                val thanks = survey.thankYou
                if (thanking && thanks != null) {
                    Text(thanks.title, style = theme.typography.title, color = colors.text, modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Polite })
                    thanks.body?.let { Text(it, style = theme.typography.body, color = colors.text) }
                    Primary(stringResource(R.string.herald_survey_done)) { actions.dismiss() }
                    return@Column
                }
                val q = survey.questions[index]
                val last = index == survey.questions.lastIndex
                val next = stringResource(if (last) R.string.herald_survey_submit else R.string.herald_survey_next)
                if (survey.questions.size > 1) {
                    Text(stringResource(R.string.herald_survey_progress, index + 1, survey.questions.size), style = theme.typography.caption, color = colors.text)
                }
                val feedback = stringResource(R.string.herald_survey_feedback)
                val prompt = if (askingFeedback) feedback else withAppName(q.prompt, appName(context))
                Text(
                    prompt,
                    style = theme.typography.title,
                    color = colors.text,
                    // A polite live region: TalkBack reads each new question as it appears, like iOS's screenChanged.
                    modifier = Modifier.padding(end = 24.dp).semantics { heading(); liveRegion = LiveRegionMode.Polite },
                )
                when (q.type) {
                    SurveyQuestionType.NPS -> {
                        for (row in listOf(0..5, 6..10)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (n in row) Choice("$n", number == n, Modifier.weight(1f), center = true) { number = n }
                                if (row.last == 10) Box(Modifier.weight(1f))
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(stringResource(R.string.herald_survey_not_likely), style = theme.typography.caption, color = colors.text)
                            Text(stringResource(R.string.herald_survey_very_likely), style = theme.typography.caption, color = colors.text)
                        }
                        Primary(next, enabled = number != null) { answer(q, number ?: 0) }
                    }
                    SurveyQuestionType.RATING -> {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            for (n in 1..5) {
                                val label = pluralStringResource(R.plurals.herald_survey_stars, n, n)
                                Box(
                                    Modifier.size(48.dp).selectable(selected = number == n, role = Role.RadioButton) { number = n }.semantics { contentDescription = label },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.Star, contentDescription = null, tint = if (n <= (number ?: 0)) colors.button else colors.text.copy(alpha = 0.25f))
                                }
                            }
                        }
                        Primary(next, enabled = number != null) { answer(q, number ?: 0) }
                    }
                    SurveyQuestionType.SINGLE_CHOICE, SurveyQuestionType.MULTIPLE_CHOICE -> {
                        for (c in q.choices) {
                            Choice(c, c in picked, Modifier.fillMaxWidth(), multiple = q.type == SurveyQuestionType.MULTIPLE_CHOICE) {
                                picked = when {
                                    q.type == SurveyQuestionType.SINGLE_CHOICE -> setOf(c)
                                    c in picked -> picked - c
                                    else -> picked + c
                                }
                            }
                        }
                        Primary(next, enabled = picked.isNotEmpty()) {
                            // Multiple choice keeps the author's order.
                            val chosen = q.choices.filter { it in picked }
                            answer(q, if (q.type == SurveyQuestionType.SINGLE_CHOICE) chosen.first() else chosen)
                        }
                    }
                    SurveyQuestionType.TEXT -> {
                        TextBox(prompt)
                        Primary(next, enabled = text.isNotBlank()) { answer(q, text.trim()) }
                    }
                    SurveyQuestionType.APP_RATING -> if (askingFeedback) {
                        TextBox(feedback)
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
            CloseButton(colors.text, actions, Modifier.align(Alignment.TopEnd))
        }
    }
}
