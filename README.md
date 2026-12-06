# Backtalk

Backtalk is a fork of [Google's TalkBack](https://github.com/google/talkback), the screen reader for blind and visually-impaired users of Android. It adds fixes and features on top of Google's source releases. It is not affiliated with Google.

## Goals

*   Make Backtalk faster and more responsive for people who use their phone quickly.
*   Bring back useful behavior from older TalkBack and other screen readers.
*   Keep the build working on Windows, Linux, and macOS.
*   Move the code to Kotlin over time. New code is written in Kotlin. Google's Java files are converted only when they already need large changes, so that new Google releases stay easy to merge.
*   Stay close to Google's releases, and merge each new one.

## Why Backtalk

Backtalk is for people who want TalkBack, but faster. If you know TalkBack, you already know Backtalk: gestures, menus and settings work as they do in TalkBack, apart from a few changed defaults listed in [Differences from TalkBack](differences.md), and anything that teaches TalkBack still applies.

When your screen reader breaks, you can't use your phone, so Backtalk changes carefully. Every pull request is read and reviewed by hand and has to be tested on a device, and new behaviour is off by default, so an update doesn't change how your phone works unless you choose it. Backtalk also stays close to Google's code, so that each new TalkBack release can be merged and Backtalk keeps up with new versions of Android.

If you'd like a screen reader that adds many more features, [SandFly](https://github.com/aaron-gh/sandfly) is a fork of Backtalk that does.

## Differences from TalkBack

Backtalk speaks sooner after each swipe and screen change, and can play its sounds and speech through a low-latency audio path. It adds a two-finger rotor, a circle menu, Pause Backtalk, direct touch for audio games, sound themes with control sounds in 3D, a vibration for every sound, a status gesture, and braille keyboard dots that follow how you hold the device. It also changes some defaults and fixes problems in TalkBack. For the full list, see [Differences from TalkBack](differences.md).

## Third-party data

The emoji names are from the [Unicode CLDR](https://cldr.unicode.org/) and the Unicode emoji data, copyright Unicode, Inc., used under the Unicode License v3, which is in `utils/src/main/assets/emoji_names/LICENSE`.

Scripts run in [QuickJS-NG](https://github.com/quickjs-ng/quickjs), copyright Fabrice Bellard, Charlie Gordon, Ben Noordhuis and Saúl Ibarra Corretgé, used under the MIT License, which is in `scripting/quickjs/src/main/assets/quickjs/LICENSE`. The build downloads its source, pinned by version and checksum in `scripting/quickjs/src/main/cpp/CMakeLists.txt`.

3D audio uses the MIT Media Lab KEMAR measurements, by Bill Gardner and Keith Martin, packed into `utils/src/main/res/raw/hrtf_kemar.bin`.

## Contributing

Before you open a pull request, please read [Contributing to Backtalk](CONTRIBUTING.md).

## Build

You need JDK 17 or newer, the Android SDK with platform 37, and NDK 27.3.13750724. The Gradle wrapper downloads the correct Gradle version, so you do not need to install Gradle.

### Linux or macOS

Set `ANDROID_SDK` to your SDK path, then run `./build.sh`. This builds the phone and watch APKs, and keeps anything else that's in `local.properties`.

### Windows

Set `ANDROID_HOME` to your SDK path, then run:

```
.\gradlew.bat assemblePhoneDebug
```

### Dependencies

Library and plugin versions are in `gradle/libs.versions.toml`. Renovate opens pull requests to update them each week, and GitHub Actions builds each pull request.

### Image descriptions

**Describe image** only reads text in images. **Describe screen** is not available.

## Install

Install the APK on your device with adb.

To build the phone APK for phones without Google Play services, add `-PbundledOcr` to the Gradle command.

On Windows, `.\deploy.ps1` builds the APK and installs it with adb. This script needs PowerShell 7. To install the last build without building again, use `-SkipBuild`.

Backtalk installs as `fyi.quin.backtalk`, so it does not replace Google's TalkBack. The two apps have separate settings. Because its app ID is its own, Backtalk also installs on GrapheneOS and other ROMs that ship the AOSP TalkBack as a system app named `com.android.talkback`.

### Moving from the old app ID

Earlier builds of Backtalk installed as `com.android.talkback`. To move to the new app ID:

1.  Update as usual. The update installs the new Backtalk next to the old one, and the accessibility settings open.
2.  Turn on the new Backtalk when asked. Your settings and custom labels come along.
3.  The old Backtalk turns itself off, and a notification asks to remove it. Tap it to uninstall the old app.

If you used the braille keyboard or an accessibility shortcut, turn them on again for the new Backtalk.

To make the switch fully automatic, grant the new app permission to change secure settings before you turn it on: `adb shell pm grant fyi.quin.backtalk android.permission.WRITE_SECURE_SETTINGS`. Then the new Backtalk turns the old one off, and moves the accessibility shortcut and the braille keyboard over, by itself.

## Updates

Each change to Backtalk is built on GitHub as a development build, on the [dev release](https://github.com/trypsynth/backtalk/releases/tag/dev) page. `backtalk.apk` is for phones and `backtalk-wear.apk` is for Wear OS watches. `backtalk-nogms.apk` is for phones without Google Play services, such as GrapheneOS without sandboxed Google Play: it carries its own model for reading text in images, so it is about 30 MB larger. Each checks for updates of its own kind. The [latest release](https://github.com/trypsynth/backtalk/releases/tag/latest) holds the last build with the old app ID, which moves old installs to the new one. Backtalk checks for a new build when it starts and about once a day. When there is one, it shows a notification with the list of changes. Tap the notification to download and install the new build. The first time, Android asks you to allow Backtalk to install apps. A watch downloads the update over Wi-Fi when a saved network is in range, rather than through the phone over Bluetooth.

To check now, go to **Check for updates** in Backtalk settings. To stop the daily checks, turn off **Automatically check for updates**.

Android only installs an update that is signed with the same key as the installed app. If you build Backtalk yourself, your build is signed with your own debug key, so it cannot be updated by the builds from GitHub. To use them, uninstall your build first.

## Run

After you install Backtalk, go to **Settings > Accessibility**. Backtalk is listed as **Backtalk** and is off by default. Turn off Google's TalkBack first, then turn on Backtalk.

On Android 13 and later, Android may refuse to turn it on and say that this is a restricted setting, because the APK didn't come from an app store. To allow it, try to turn on Backtalk once, then go to **Settings > Apps > Backtalk**, open **More options**, and choose **Allow restricted settings**. Then turn on Backtalk again. The names of these items can differ between phones.

## Android TV

Backtalk includes the Android TV support from Google's TalkBack, and the same `backtalk.apk` installs on Android TV and Google TV. It has been tried on an Android 10 TV emulator, but not yet on a real TV.

1.  Turn on developer options and network debugging on the TV, then connect to it with `adb connect` and the TV's IP address.
2.  Install the APK with `adb install backtalk.apk`.
3.  Turn on Backtalk in the TV's accessibility settings. On most Android TVs, this is **Settings** > **Device Preferences** > **Accessibility**.

To open Backtalk settings, choose **Backtalk settings** in the apps on the TV home screen. TVs often don't show notifications, so to update, go to **Check for updates** in Backtalk settings. Pause Backtalk isn't available on TVs, because a TV remote often has no way to resume it.

## Debug tools

Debug builds include tools to find lag:

*   The `BacktalkStall` logcat tag logs each time the main thread is blocked for more than 100 ms, with the code that was running.
*   The `BacktalkGesture` logcat tag logs touch state changes and each gesture that Backtalk detects.
*   Event processing has trace sections, which show in [Perfetto](https://perfetto.dev) system traces.
