package com.lean.reddittube.ui.tv

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration

const val PREF_FORCE_TV = "pref_force_tv"
const val PREF_TV_COLUMNS = "pref_tv_columns"
const val DEFAULT_TV_COLUMNS = 4

/** True on an Android TV, or when the debug switch forces the TV layout on a phone. */
fun isTvMode(context: Context): Boolean {
    val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    return uiMode?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        context.getSharedPreferences(com.lean.reddittube.utils.APP_PREFS, Context.MODE_PRIVATE).getBoolean(PREF_FORCE_TV, false)
}
