# Android development

Run unit tests:

```sh
ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew -p android/common testDebugUnitTest
```

Build the React Native module:

```sh
ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew -p android :lib:assembleDebug
```

Run the standalone verification app (debug + R8 release):

```sh
ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew -p android/verification :app:assembleDebug :app:assembleRelease
```

Instrumented tests run from Android Studio on a device or emulator.

The repository `gradlew` is intentionally stored with LF line endings; do not
commit CRLF shell scripts.
