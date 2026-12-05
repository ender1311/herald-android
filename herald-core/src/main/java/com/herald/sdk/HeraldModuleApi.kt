package com.herald.sdk

import android.content.Context

/** Marks the hooks Herald's own modules (herald-geofence, herald-ui) use. Not part of the public API; it can change in any release. */
@RequiresOptIn(message = "For Herald's own modules; not part of the public API.", level = RequiresOptIn.Level.ERROR)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION)
annotation class HeraldModuleApi

/** What [Herald.configure] was given, for Herald's own modules. */
class HeraldModuleConfig internal constructor(val context: Context, val appKey: String, val endpoint: String)
