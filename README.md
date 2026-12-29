# Chargeflow

Android battery monitor (Android 8 or later). No internet access, no permissions, no ads.

- `MainActivity.java` reads the battery once a second.
- `app/src/main/assets/index.html` is the whole interface. Open it in a browser to see it with simulated numbers.

Build: open the folder in Android Studio and press Run, or run `./gradlew assembleRelease`.
The APK lands in `app/build/outputs/apk/release/`.

The signing key in this folder is for personal use only. Create a private one before publishing.
