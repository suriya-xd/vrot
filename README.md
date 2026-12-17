# Vrot

A personal, Android-only digital wellness app: per-app screen time, a short-form (Shorts / Reels) blocker, per-app session timers with cooldown lockouts, and a daily short-form counter widget. Built from [SPEC.md](SPEC.md). Kotlin, Jetpack Compose, Material 3. Everything stays on the device, unless you turn on the optional GitHub reports in Settings (SPEC F4).

Status: M1–M6 done (M6 was built before M5 at the owner's request). 0.4.0 replaced the block screen's pauses (SPEC F1) with one daily watch time shared by all blocked feeds. 0.5.0 split the Limits tab into Shorts and Apps and moved short-video history into Stats. 0.5.1 removed the "available again" notification. 0.6.0 added optional daily reports to GitHub (Settings → Reports, SPEC F4), off by default. Next: M7 (hardening). See SPEC.md → Build milestones.

## Build

Needs the Android SDK (platform 37) and a JDK 17+ to run Gradle 9. Android Studio's bundled JDK works:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
.\gradlew.bat assembleDebug        # APK: app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat testDebugUnitTest    # JVM unit tests (JUnit 5)
.\gradlew.bat lintDebug
```

`local.properties` must point `sdk.dir` at your SDK (Android Studio writes it for you).

## Sideload

With USB debugging on: `.\gradlew.bat installDebug`, or copy the APK to the phone and open it (allow "Install unknown apps" for your file manager).

## Allow restricted settings (Android 13+)

Android blocks accessibility services for sideloaded apps until you allow it once:

1. Try to turn on **Vrot protection** in Settings → Accessibility once (it will be greyed out or show a "Restricted setting" dialog).
2. Open Settings → Apps → **Vrot** (App info).
3. Tap the **⋮** menu in the top-right corner → **Allow restricted settings**, and confirm.
4. Go back to Settings → Accessibility and turn on **Vrot protection**.

The onboarding flow walks through this and opens App info for you.
