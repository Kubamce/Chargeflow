# Chargeflow

Android battery monitor (Android 8 or later). No internet access and no ads.
Live updates and alerts are optional and use the notification permission.

- `MainActivity.java` shows the interface and reads the battery once a second.
- `LiveService.java` keeps the widget, notification and alerts live in the background.
- `ChargeLog.java` stores the charge history and monthly capacity.
- `ChargeWidget.java` draws the home screen widget.
- `app/src/main/assets/index.html` is the whole interface. Open it in a browser to see it with simulated numbers.

Build: open the folder in Android Studio and press Run, or run `./gradlew assembleRelease`.
The APK lands in `app/build/outputs/apk/release/`.

The signing key in this folder is for personal use only. Create a private one before publishing.
