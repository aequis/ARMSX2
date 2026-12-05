# Quest port

This work carries the Quest stereo, OpenXR screen, Touch mapping, rumble, and VR settings from [ARMSX2-3D](https://github.com/SgtBilko76/ARMSX2-3D) onto ARMSX2.

- ARMSX2 base: `ac75e415f3b7a29701c7b5a068587fca4e8b84ba`.
- Quest source: `6b9cf9d52105bfb90355f331c7741685671f9e5e`.
- The Quest fork's upstream parent `fe4f8019acb38113bbf8af808359beab53c716e8` and the rewritten upstream commit `1f024760e2832505c2fc1ad100bade56ffaa59c2` have the same Git tree. The Quest changes were ported from that common source snapshot.

## Build a debug APK

Install a JDK, Android SDK Platform 37, Android Build Tools, NDK `29.0.14206865`, and CMake `3.31.6`. Set `ANDROID_HOME` to the SDK. From `platforms/android` run:

```sh
python3 app/src/main/cpp/3rdparty/shaderc/utils/git-sync-deps
rustup target add aarch64-linux-android
./gradlew :app:assembleQuestDebug
```

The APK is at `app/build/outputs/apk/quest/debug/app-quest-debug.apk`. It is a debug-signed development build; it may not install over an existing app signed with a different key. It uses the same package name (`com.armsx2`) as upstream.

The port has passed a full Quest debug APK build, host controller-mapping tests, renderer compilation, and shader validation. Stereo output, OpenXR lifecycle, controller input, and rumble still require testing on a headset with a game.
