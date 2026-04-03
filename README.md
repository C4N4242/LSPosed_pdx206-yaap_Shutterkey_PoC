# LSPosed_ShutterKey_PoC

PoC module for Xperia shutter key long-press customization.

## Build notes
1. Put Xposed API jar at `app/libs/api-82.jar`.
2. Build with Android Gradle Plugin 8.4.2 and Kotlin 1.9.24.
3. Install APK, enable in LSPosed, and scope to `android` and `com.android.settings`.

## Features
- Hooks `PhoneWindowManager.interceptKeyBeforeQueueing`
- Consumes long-press on `KEYCODE_CAMERA`
- Injects Settings preference entry to pick launch app
- Shares selected package through exported `ContentProvider`
