package com.herald.ui

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.herald.sdk.Herald
import com.herald.sdk.HeraldModuleApi
import com.herald.sdk.InAppMessage
import com.herald.sdk.ScreensAction
import com.herald.sdk.ScreensButton
import kotlinx.coroutines.launch

/**
 * Onboarding screens, as on iOS: full-screen pages swiped in order, with progress dots and an optional Skip. Sends
 * `screens_viewed` (`messageId`, `page`, 1-based) the first time each page shows, `screens_button_tapped`
 * (+ `buttonId`) for every button, and `screens_completed` when a button on the last page ends the flow. Skip, back and
 * Close on an earlier page end it without completing.
 */
@Composable
fun ScreensMessageView(message: InAppMessage, actions: InAppMessageActions, theme: HeraldTheme) {
    val screens = message.content.screens ?: return
    val colors = messageColors(message.style, theme)
    val pager = rememberPagerState { screens.pages.size }
    val scope = rememberCoroutineScope()
    val activity = LocalContext.current as? Activity
    val viewed = remember { mutableSetOf<Int>() }
    LaunchedEffect(pager.currentPage) {
        if (viewed.add(pager.currentPage)) {
            Herald.track("screens_viewed", mapOf("messageId" to screens.id, "page" to pager.currentPage + 1))
        }
    }

    fun finish(completed: Boolean) {
        if (completed) Herald.track("screens_completed", mapOf("messageId" to screens.id))
        actions.dismiss()
    }

    fun advance(index: Int) {
        if (index == screens.pages.lastIndex) finish(completed = true) else scope.launch { pager.animateScrollToPage(index + 1) }
    }

    fun tap(button: ScreensButton, index: Int) {
        Herald.track("screens_button_tapped", mapOf("messageId" to screens.id, "page" to index + 1, "buttonId" to button.id))
        actions.clicked(button.id)
        val last = index == screens.pages.lastIndex
        when (button.action) {
            ScreensAction.NEXT -> advance(index)
            ScreensAction.CLOSE -> finish(completed = last)
            ScreensAction.DEEPLINK -> {
                button.url?.let(Herald::openUrl)
                finish(completed = last)
            }
            ScreensAction.PUSH_PERMISSION -> {
                // The system prompt (or the app's notification settings) shows over the next page; Herald reads the
                // answer on resume.
                activity?.let(::askForPush)
                advance(index)
            }
        }
    }

    val safeTop = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { index ->
                val page = screens.pages[index]
                val progress = stringResource(R.string.herald_screens_progress, index + 1, screens.pages.size)
                // The image full-bleed to the top edge (a soft dark gradient keeps Skip and the status bar readable),
                // then the title and body (scrolling at large text), and the buttons pinned above the dots.
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        if (page.imageUrl != null) {
                            Box {
                                CardImage(page.imageUrl, description = null, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
                                Box(
                                    Modifier.fillMaxWidth().height(safeTop + 64.dp)
                                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent))),
                                )
                            }
                        } else {
                            Spacer(Modifier.height(safeTop + 56.dp))
                        }
                        Column(Modifier.padding(horizontal = theme.spacing * 1.5f).padding(top = theme.spacing)) {
                            Text(
                                page.title,
                                style = theme.typography.title,
                                color = colors.text,
                                modifier = Modifier.fillMaxWidth().semantics(properties = headerSemantics).semantics {
                                    if (screens.pages.size > 1) stateDescription = progress
                                },
                            )
                            page.body?.let {
                                Spacer(Modifier.height(6.dp))
                                Text(it, style = theme.typography.body, color = colors.text, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    Column(
                        Modifier.padding(horizontal = theme.spacing * 1.5f).padding(top = theme.spacing),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        page.buttons.forEachIndexed { k, button ->
                            Button(
                                onClick = { tap(button, index) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                shape = RoundedCornerShape(colors.cornerRadius),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (k == 0) colors.button else Color.Transparent,
                                    contentColor = if (k == 0) colors.buttonText else colors.text,
                                ),
                            ) { Text(button.text, style = theme.typography.button) }
                        }
                    }
                }
            }
            if (screens.pages.size > 1) {
                Row(
                    Modifier.align(Alignment.CenterHorizontally).padding(top = theme.spacing / 2, bottom = theme.spacing).clearAndSetSemantics {},
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    screens.pages.indices.forEach { i ->
                        Box(Modifier.size(8.dp).background(colors.text.copy(alpha = if (i == pager.currentPage) 1f else 0.25f), CircleShape))
                    }
                }
            } else {
                Spacer(Modifier.height(theme.spacing))
            }
        }
        // Skip leaves with the last page: there, the page's own buttons end the flow.
        if (screens.skippable && pager.currentPage < screens.pages.lastIndex) {
            val onImage = screens.pages[pager.currentPage].imageUrl != null
            TextButton(
                onClick = actions::dismiss,
                modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.herald_screens_skip), style = theme.typography.button, color = if (onImage) Color.White else colors.text)
            }
        }
    }
}

/**
 * Notifications are off and the system prompt can't turn them on: below Android 13, already granted (switched off in
 * settings), or denied for good (asked before and no rationale to show).
 */
internal fun needsNotificationSettings(sdkInt: Int, enabled: Boolean, granted: Boolean, askedBefore: Boolean, rationale: Boolean): Boolean =
    !enabled && (sdkInt < 33 || granted || (askedBefore && !rationale))

@OptIn(HeraldModuleApi::class)
private fun askForPush(activity: Activity) {
    val enabled = activity.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: true
    val granted = Build.VERSION.SDK_INT < 33 ||
        activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val rationale = Build.VERSION.SDK_INT >= 33 && activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
    if (needsNotificationSettings(Build.VERSION.SDK_INT, enabled, granted, Herald.pushPermissionRequested(activity), rationale)) {
        activity.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName),
        )
    } else {
        Herald.requestPushAuthorization(activity)
    }
}
