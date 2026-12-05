package com.herald.ui

import android.graphics.Rect
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.herald.sdk.Herald
import com.herald.sdk.InAppMessage
import java.lang.ref.WeakReference

/**
 * Registers [view] as the anchor [id] that tooltip messages point at (for example `"log-workout"`). Call it once the
 * view is laid out on screen; Herald keeps a weak reference. A tooltip whose anchor isn't on screen waits until it
 * is, until the message expires. Main thread.
 */
fun Herald.registerAnchor(id: String, view: View) {
    TooltipAnchors.views[id] = WeakReference(view)
    // A tooltip may be waiting for this anchor.
    if (TooltipAnchors.waiting.remove(id)) showNext()
}

/** Main thread only. */
internal object TooltipAnchors {
    val views = mutableMapOf<String, WeakReference<View>>()

    /** Anchors a tooltip couldn't show for, so registering one retries it. */
    val waiting = mutableSetOf<String>()

    /** The anchor's visible bounds in its window, in pixels, while it is shown; else null. */
    fun bounds(id: String): Rect? {
        val view = views[id]?.get() ?: return null
        if (!view.isAttachedToWindow || !view.isShown) return null
        val loc = IntArray(2).also(view::getLocationInWindow)
        val rect = Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
        return rect.takeIf { view.getGlobalVisibleRect(Rect()) }
    }
}

/**
 * A small bubble pointing at the app's registered anchor view, as on iOS: below it when the anchor is in the top half
 * of the screen, above it otherwise. Title, body and one button (Got it when the message has none). Tapping outside
 * the bubble, or back, dismisses.
 */
@Composable
fun TooltipMessageView(message: InAppMessage, actions: InAppMessageActions, theme: HeraldTheme) {
    val colors = messageColors(message.style, theme)
    val density = LocalDensity.current
    var originY by remember { mutableStateOf(0f) }
    var originX by remember { mutableStateOf(0f) }
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .onGloballyPositioned { originX = it.boundsInWindow().left; originY = it.boundsInWindow().top }
            .pointerInput(Unit) { detectTapGestures { actions.dismiss() } },
    ) {
        // Read on every layout: a view that left the screen after the tooltip showed closes it.
        val anchor = TooltipAnchors.bounds(message.content.tooltipAnchor ?: "")
        if (anchor == null) {
            LaunchedEffect(Unit) { actions.dismiss() }
            return@BoxWithConstraints
        }
        with(density) {
            val top = (anchor.top - originY).toDp()
            val bottom = (anchor.bottom - originY).toDp()
            val midX = (anchor.exactCenterX() - originX).toDp()
            val below = (anchor.exactCenterY() - originY).toDp() < maxHeight / 2
            val width = minOf(300.dp, maxWidth - theme.spacing * 2)
            val left = (midX - width / 2).coerceIn(theme.spacing, maxWidth - width - theme.spacing)
            val tip = (midX - left).coerceIn(16.dp, width - 16.dp)
            // Scrolls when large text makes it taller than the room beside the anchor.
            val room = (if (below) maxHeight - bottom - 24.dp else top - 24.dp).coerceAtLeast(120.dp)
            Column(
                Modifier.width(width)
                    .offset(x = left)
                    .then(if (below) Modifier.offset(y = bottom + 4.dp) else Modifier.align(Alignment.BottomStart).padding(bottom = maxHeight - top + 4.dp))
                    // Taps inside the bubble don't dismiss.
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                if (below) Arrow(colors, up = true, tip)
                Column(
                    Modifier.fillMaxWidth()
                        .shadow(8.dp, RoundedCornerShape(colors.cornerRadius))
                        .background(colors.background, RoundedCornerShape(colors.cornerRadius))
                        .heightIn(max = room)
                        .verticalScroll(rememberScrollState())
                        .padding(theme.spacing),
                ) {
                    message.content.header?.let {
                        Text(it, style = theme.typography.title, color = colors.text, modifier = Modifier.semantics(properties = headerSemantics))
                    }
                    message.content.body?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = theme.typography.body, color = colors.text)
                    }
                    Spacer(Modifier.height(8.dp))
                    val button = message.content.buttons.firstOrNull()
                    Button(
                        onClick = { if (button != null) actions.buttonClicked(button) else actions.dismiss() },
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(colors.cornerRadius),
                        colors = ButtonDefaults.buttonColors(containerColor = colors.button, contentColor = colors.buttonText),
                    ) { Text(button?.text ?: stringResource(R.string.herald_tooltip_got_it), style = theme.typography.button) }
                }
                if (!below) Arrow(colors, up = false, tip)
            }
        }
    }
}

@Composable
private fun Arrow(colors: MessageColors, up: Boolean, x: androidx.compose.ui.unit.Dp) {
    val shape = remember(up) {
        GenericShape { size, _ ->
            moveTo(0f, if (up) size.height else 0f)
            lineTo(size.width / 2, if (up) 0f else size.height)
            lineTo(size.width, if (up) size.height else 0f)
            close()
        }
    }
    Box(Modifier.offset(x = x - 8.dp).size(16.dp, 8.dp).background(colors.background, shape))
}
