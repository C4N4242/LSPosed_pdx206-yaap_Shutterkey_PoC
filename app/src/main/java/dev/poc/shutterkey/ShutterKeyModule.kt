package dev.poc.shutterkey

import android.app.ActivityManager
import android.app.ActivityTaskManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.view.KeyEvent
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class ShutterKeyModule : IXposedHookLoadPackage {
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        when (lpparam.packageName) {
            "android" -> hookPhoneWindowManager(lpparam)
            "com.android.settings" -> hookSettingsUi(lpparam)
        }
    }

    private fun hookPhoneWindowManager(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pwmClass = XposedHelpers.findClassIfExists(
            "com.android.server.policy.PhoneWindowManager",
            lpparam.classLoader
        ) ?: return

        XposedBridge.hookAllMethods(
            pwmClass,
            "interceptKeyBeforeQueueing",
            object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    val event = param.args.getOrNull(0) as? KeyEvent ?: return
                    if (event.keyCode != KeyEvent.KEYCODE_CAMERA) return

                    if (event.action == KeyEvent.ACTION_DOWN && isLongPressDown(event)) {
                        val consumed = handleCameraLongPress(param.thisObject, event)
                        if (consumed) {
                            consumedDownTime = event.downTime
                            param.result = 0
                        }
                        return
                    }

                    if (event.action == KeyEvent.ACTION_UP && consumedDownTime == event.downTime) {
                        consumedDownTime = -1L
                        param.result = 0
                    }
                }
            }
        )

        XposedBridge.log("$TAG: hooked PhoneWindowManager.interceptKeyBeforeQueueing")
    }

    private fun hookSettingsUi(lpparam: XC_LoadPackage.LoadPackageParam) {
        val dashboardClass = XposedHelpers.findClassIfExists(
            "com.android.settings.dashboard.DashboardFragment",
            lpparam.classLoader
        ) ?: return

        XposedBridge.hookAllMethods(
            dashboardClass,
            "onCreatePreferences",
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val fragment = param.thisObject ?: return
                    if (!isInjectionTarget(fragment.javaClass.name)) return

                    val context = XposedHelpers.callMethod(fragment, "getContext") as? Context ?: return
                    val screen = XposedHelpers.callMethod(fragment, "getPreferenceScreen") ?: return

                    val existed = XposedHelpers.callMethod(screen, "findPreference", PREF_ENTRY_KEY)
                    if (existed != null) {
                        val summary = buildSummary(context)
                        XposedHelpers.callMethod(existed, "setSummary", summary)
                        return
                    }

                    val prefClass = XposedHelpers.findClass(
                        "androidx.preference.Preference",
                        fragment.javaClass.classLoader
                    )
                    val pref = XposedHelpers.newInstance(prefClass, context)

                    XposedHelpers.callMethod(pref, "setKey", PREF_ENTRY_KEY)
                    XposedHelpers.callMethod(pref, "setTitle", context.getString(R.string.pref_title))
                    XposedHelpers.callMethod(pref, "setSummary", buildSummary(context))

                    val intent = Intent().apply {
                        component = ComponentName("dev.poc.shutterkey", "dev.poc.shutterkey.AppPickerActivity")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    XposedHelpers.callMethod(pref, "setIntent", intent)
                    XposedHelpers.callMethod(screen, "addPreference", pref)
                }
            }
        )

        XposedBridge.log("$TAG: hooked Settings DashboardFragment.onCreatePreferences")
    }

    private fun isLongPressDown(event: KeyEvent): Boolean {
        if (event.repeatCount <= 0) return false
        val hasLongPressFlag = (event.flags and KeyEvent.FLAG_LONG_PRESS) != 0
        if (hasLongPressFlag) return true
        val elapsed = SystemClock.uptimeMillis() - event.downTime
        return elapsed >= LONG_PRESS_THRESHOLD_MS
    }

    private fun handleCameraLongPress(phoneWindowManager: Any, event: KeyEvent): Boolean {
        if (consumedDownTime == event.downTime) return true

        val context = XposedHelpers.getObjectField(phoneWindowManager, "mContext") as? Context
            ?: return false

        val selectedPackage = readSelectedPackage(context)
        if (selectedPackage.isBlank()) {
            XposedBridge.log("$TAG: no selected package, keep default behavior")
            return false
        }

        if (isPackageOnTop(context, selectedPackage)) {
            XposedBridge.log("$TAG: target already foreground, skip launch")
            return true
        }

        return launchPackage(context, selectedPackage)
    }

    private fun readSelectedPackage(context: Context): String {
        val uri: Uri = PrefContract.CONTENT_URI.buildUpon()
            .appendQueryParameter(PrefContract.COL_KEY, PrefContract.KEY_SELECTED_PACKAGE)
            .build()

        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val valueIdx = cursor.getColumnIndex(PrefContract.COL_VALUE)
                if (valueIdx >= 0) {
                    return cursor.getString(valueIdx).orEmpty().trim()
                }
            }
        }
        return ""
    }

    private fun isPackageOnTop(context: Context, packageName: String): Boolean {
        return try {
            val atmService = ActivityTaskManager.getService()
            val taskInfo = atmService.focusedRootTaskInfo
            taskInfo?.topActivity?.packageName == packageName
        } catch (_: Throwable) {
            @Suppress("DEPRECATION")
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            @Suppress("DEPRECATION")
            val top = am?.getRunningTasks(1)?.firstOrNull()?.topActivity?.packageName
            top == packageName
        }
    }

    private fun launchPackage(context: Context, packageName: String): Boolean {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        launchIntent.action = Intent.ACTION_MAIN
        launchIntent.addCategory(Intent.CATEGORY_LAUNCHER)
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        return try {
            context.startActivity(launchIntent)
            XposedBridge.log("$TAG: launched package=$packageName")
            true
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: launch failed for $packageName, ${t.message}")
            false
        }
    }

    private fun buildSummary(context: Context): String {
        val pkg = readSelectedPackage(context)
        if (pkg.isBlank()) {
            return context.getString(R.string.pref_summary_none)
        }
        return pkg
    }

    private fun isInjectionTarget(className: String): Boolean {
        return className.contains("Gesture", ignoreCase = true) ||
            className.contains("SystemDashboard", ignoreCase = true)
    }

    companion object {
        private const val TAG = "ShutterKeyPoC"
        private const val PREF_ENTRY_KEY = "pdx206_shutter_key_launch_app"
        private const val LONG_PRESS_THRESHOLD_MS = 500L
        @Volatile
        private var consumedDownTime: Long = -1L
    }
}
