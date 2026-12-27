# Jarvis

A local-first personal assistant for Android, built in Kotlin and Jetpack Compose.

## Working in 0.2.0 (needs testing on the tablet)
- On-device AI (Gemma 4 E2B) after importing the model file
- Chat screen with saved history
- Voice input (Android speech service; offline only if an offline language pack is installed) and spoken replies
- `open <app>` and `open settings`, each with a confirmation
- `speak slower` and `speak faster` to change voice speed
- `remember <fact>`, `show memory`, `forget <number>`

## Not built yet
"Hey Yuji" wake word, Hindi, wake word, reminders, notifications, accessibility control, agent planner, memory export.

## Get the APK
1. Open the **Actions** tab and tap the newest successful **Build APK** run.
2. Under **Artifacts**, download `jarvis-debug-apk`.
3. Unzip it, tap `app-debug.apk`, and allow installing from that app.

To rebuild: **Actions → Build APK → Run workflow**.

## Load the model
1. Download `gemma-4-E2B-it.litertlm` (2.6 GB) from https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/tree/main
2. In the app, tap **Import model** and pick the file.
3. After it says ready, you can delete the download.

## Dependencies
Android Gradle Plugin 8.13.0, Kotlin 2.3.0, LiteRT-LM 0.21.0, Gradle 8.13, Compose BOM 2024.12.01, JDK 17.
