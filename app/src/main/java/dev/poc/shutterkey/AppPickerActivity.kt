package dev.poc.shutterkey

import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class AppPickerActivity : AppCompatActivity() {
    private data class AppEntry(
        val label: String,
        val packageName: String
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.picker_title)

        val listView = ListView(this)
        setContentView(listView)

        val currentPackage = readCurrentPackage()
        val entries = queryLaunchableApps()
        val rows = entries.map { entry ->
            if (entry.packageName == currentPackage) {
                "✓ ${entry.label} (${entry.packageName})"
            } else {
                "${entry.label} (${entry.packageName})"
            }
        }

        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, rows)
        listView.setOnItemClickListener { _, _, position, _ ->
            val picked = entries[position]
            val values = ContentValues().apply {
                put(PrefContract.COL_KEY, PrefContract.KEY_SELECTED_PACKAGE)
                put(PrefContract.COL_VALUE, picked.packageName)
            }
            contentResolver.update(PrefContract.CONTENT_URI, values, null, null)
            Toast.makeText(this, "${picked.label} を選択しました", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun queryLaunchableApps(): List<AppEntry> {
        val launchIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val flags = PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
        val resolved = packageManager.queryIntentActivities(launchIntent, flags)
        return resolved
            .map {
                val label = it.loadLabel(packageManager)?.toString().orEmpty().ifBlank {
                    it.activityInfo.packageName
                }
                AppEntry(label = label, packageName = it.activityInfo.packageName)
            }
            .distinctBy { it.packageName }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }

    private fun readCurrentPackage(): String {
        val uri = PrefContract.CONTENT_URI.buildUpon()
            .appendQueryParameter(PrefContract.COL_KEY, PrefContract.KEY_SELECTED_PACKAGE)
            .build()
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(PrefContract.COL_VALUE)
                if (idx >= 0) {
                    return c.getString(idx).orEmpty()
                }
            }
        }
        return ""
    }
}
