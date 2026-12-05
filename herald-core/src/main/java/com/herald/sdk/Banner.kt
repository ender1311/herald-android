package com.herald.sdk

/**
 * The banner Herald picked for this person in one of the app's placements (Settings › Placements in the console).
 * Show it with herald-ui's `BannerView(placement)`, or in your own UI from [Herald.banner]; custom UIs report what
 * happened with [Herald.logImpression] and [Herald.logClick]. Timestamps are epoch milliseconds.
 */
data class Banner(
    val id: String,
    /** The placement key the app asks for, such as `home_top`. */
    val placement: String,
    val title: String?,
    val body: String?,
    val imageUrl: String?,
    /** The button text, when the banner has one. */
    val cta: String?,
    /** Deep link or web URL opened on click. */
    val url: String?,
    val expiresAt: Long?,
    /** Herald decision this banner came from; sent back with interactions so the outcome is attributed. */
    val decisionId: String?,
)
