package com.lean.reddittube.data

import android.content.Context

/** Which kinds of posts the feeds keep: set in Settings, applied when a feed is parsed. */
object MediaMode {
    const val PREF = "pref_media_mode"
    const val VIDEOS = "Videos"
    const val GIFS = "GIFs & Videos"
    const val ALL = "All"
    val options = listOf(VIDEOS, GIFS, ALL)

    fun get(context: Context): String {
        val v = context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE).getString(PREF, GIFS)
        return if (v in options) v!! else GIFS
    }

    /** Appended to feed cache keys; empty for the default so existing caches stay valid. */
    fun cacheSuffix(mode: String): String = if (mode == GIFS) "" else "_" + mode.take(3)
}
