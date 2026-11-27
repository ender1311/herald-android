package com.herald.fcm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.herald.sdk.Herald

/** Previous and Next on a push story: shows the requested page under the same notification id. */
class HeraldStoryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val extras = intent.getBundleExtra(HeraldNotifications.EXTRA_STORY_DATA) ?: return
        val data = extras.keySet().associateWith { extras.getString(it).orEmpty() }
        val page = intent.getIntExtra(HeraldNotifications.EXTRA_STORY_PAGE, 0)
        if (!Herald.isEnabled(context)) return
        val pending = goAsync()
        // The page's image downloads off the main thread.
        Thread {
            try {
                HeraldNotifications.showStory(context.applicationContext, data, page)
            } catch (e: Exception) {
                Log.w("Herald", "Could not show story page", e)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
