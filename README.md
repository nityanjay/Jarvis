# Jarvis

A local-first personal assistant for Android, built in Kotlin and Jetpack Compose.

## Working in 0.1.1 (needs testing on the tablet)
- Chat screen with saved history
- Voice input (Android speech service; offline only if an offline language pack is installed) and spoken replies
- `open <app>` and `open settings`, each with a confirmation
- `speak slower` and `speak faster` to change voice speed
- `remember <fact>`, `show memory`, `forget <number>`

## Not built yet
Local AI model, Hindi, wake word, reminders, notifications, accessibility control, agent planner, memory export.

## Get the APK
1. Open the **Actions** tab and tap the newest successful **Build APK** run.
2. Under **Artifacts**, download `jarvis-debug-apk`.
3. Unzip it, tap `app-debug.apk`, and allow installing from that app.

To rebuild: **Actions → Build APK → Run workflow**.

## Dependencies
Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Gradle 8.9, Compose BOM 2024.12.01, JDK 17.
