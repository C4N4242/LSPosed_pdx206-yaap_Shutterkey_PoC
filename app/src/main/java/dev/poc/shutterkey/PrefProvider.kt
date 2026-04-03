package dev.poc.shutterkey

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri

class PrefProvider : ContentProvider() {
    private val matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
        addURI(PrefContract.AUTHORITY, "pref", CODE_PREF)
    }

    override fun onCreate(): Boolean = true

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        if (matcher.match(uri) != CODE_PREF) {
            throw IllegalArgumentException("Unknown URI: $uri")
        }

        val ctx = context ?: throw IllegalStateException("Context unavailable")
        val key = uri.getQueryParameter(PrefContract.COL_KEY) ?: PrefContract.KEY_SELECTED_PACKAGE
        val value = ctx.createDeviceProtectedStorageContext()
            .getSharedPreferences(PrefContract.PREFS_NAME, 0)
            .getString(key, "")
            .orEmpty()

        return MatrixCursor(arrayOf(PrefContract.COL_KEY, PrefContract.COL_VALUE)).apply {
            addRow(arrayOf(key, value))
        }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.${PrefContract.AUTHORITY}.pref"

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        update(uri, values, null, null)
        return uri
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        if (matcher.match(uri) != CODE_PREF) {
            throw IllegalArgumentException("Unknown URI: $uri")
        }
        val ctx = context ?: return 0
        val key = selectionArgs?.firstOrNull() ?: PrefContract.KEY_SELECTED_PACKAGE
        val ok = ctx.createDeviceProtectedStorageContext()
            .getSharedPreferences(PrefContract.PREFS_NAME, 0)
            .edit()
            .remove(key)
            .commit()
        if (ok) {
            ctx.contentResolver.notifyChange(uri, null)
            return 1
        }
        return 0
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int {
        if (matcher.match(uri) != CODE_PREF) {
            throw IllegalArgumentException("Unknown URI: $uri")
        }
        val ctx = context ?: return 0
        val key = values?.getAsString(PrefContract.COL_KEY) ?: PrefContract.KEY_SELECTED_PACKAGE
        val value = values?.getAsString(PrefContract.COL_VALUE) ?: return 0

        val ok = ctx.createDeviceProtectedStorageContext()
            .getSharedPreferences(PrefContract.PREFS_NAME, 0)
            .edit()
            .putString(key, value)
            .commit()

        if (ok) {
            ctx.contentResolver.notifyChange(uri, null)
            return 1
        }
        return 0
    }

    companion object {
        private const val CODE_PREF = 1
    }
}
