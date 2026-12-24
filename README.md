# Chosan Android

Android WebView wrapper project. The Android app loads `app/src/main/assets/index.html` locally.

## Build APK

Push to `main`/`master`, or run **Android APK** from the Actions tab. Download `chosan-debug-apk` from the completed workflow run.

## Add the original web app

Replace `app/src/main/assets/index.html` with the supplied app HTML. Copy any CSS, JavaScript, fonts, and images into the same assets directory and update relative paths. Then push the changes; GitHub Actions will build a fresh APK.

This workflow currently produces an unsigned debug APK for testing, not a Play Store release build.
