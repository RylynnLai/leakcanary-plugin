# LeakCanary Assistant

Android Studio plugin for projects that already integrate LeakCanary.

Current capabilities:

- discover connected devices through `adb`
- infer Android application IDs from the opened project
- pull LeakCanary-related logcat output and on-device artifacts
- cache raw results locally
- show leak records in a Tool Window
- jump from a leak record to matching source files when possible

## Build

This project targets the locally installed Android Studio defined by `androidStudioPath`
in `gradle.properties`.

```bash
./gradlew buildPlugin
```

## Notes

- The plugin assumes `adb` is available either in `PATH` or under the local Android SDK.
- v1 prefers parsing logcat and text artifacts; `.hprof` files are cached and exposed but
  are not deeply analyzed inside the IDE yet.
