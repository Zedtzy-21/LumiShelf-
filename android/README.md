# LumiShelf Android

Kotlin + Jetpack Compose · `com.lumishelf.app` · Min SDK 26 · Target SDK 34.

Open this folder in Android Studio and sync Gradle. Then run `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` after creating the Gradle wrapper. Full API contract notes, QA matrix and limitations are in `QA_ANDROID_EVIDENCE.md`.

Backend requests use `https://lumishelf-api.wasmer.app/`, automatically send the persistent `x-device-id`, and add a Bearer token only for a signed-in session. Supabase Auth uses the configured project URL and publishable key. Catalog retrieval paginates at 100 items because the backend enforces that maximum. Favorites sync via authenticated backend routes; downloaded-file history is local because the inspected backend does not expose a downloads-history read endpoint.
