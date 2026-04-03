package dev.poc.shutterkey

import android.net.Uri

object PrefContract {
    const val AUTHORITY = "dev.poc.shutterkey.pref"
    val CONTENT_URI: Uri = Uri.parse("content://$AUTHORITY/pref")

    const val PREFS_NAME = "shutter_key_prefs"
    const val KEY_SELECTED_PACKAGE = "selected_package"

    const val COL_KEY = "key"
    const val COL_VALUE = "value"
}
