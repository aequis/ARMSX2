# Quest port

This work carries the Quest stereo, OpenXR screen, Touch mapping, rumble, and VR settings from [ARMSX2-3D](https://github.com/SgtBilko76/ARMSX2-3D) onto ARMSX2.

- ARMSX2 base: `ac75e415f3b7a29701c7b5a068587fca4e8b84ba`.
- Quest source: `6b9cf9d52105bfb90355f331c7741685671f9e5e`.
- The Quest fork's upstream parent `fe4f8019acb38113bbf8af808359beab53c716e8` and the rewritten upstream commit `1f024760e2832505c2fc1ad100bade56ffaa59c2` have the same Git tree. The Quest changes were ported from that common source snapshot.

## Build a Quest APK

Install a JDK, Android SDK Platform 37, Android Build Tools, NDK `29.0.14206865`, and CMake `3.31.6`. Set `ANDROID_HOME` to the SDK. From `platforms/android` run:

```sh
python3 app/src/main/cpp/3rdparty/shaderc/utils/git-sync-deps
rustup target add aarch64-linux-android
./gradlew :app:assembleQuestRelease
```

The optimized APK is at `app/build/outputs/apk/quest/release/app-quest-release.apk`. Use this build for headset testing and performance comparisons: debug builds spend considerably more time composing the Android menu.

For debugging, run `./gradlew :app:assembleQuestDebug` instead; its APK is at `app/build/outputs/apk/quest/debug/app-quest-debug.apk`. Both variants use the upstream package name (`com.armsx2`). By default they use the debug signing key, but the release build uses the configured release signing key when one is available. Android will not install an APK over an app signed with a different key.
