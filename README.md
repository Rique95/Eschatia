# Eschatía

*Write. Imagine. Create.*

Eschatía is a quiet Android app for capturing thoughts, ideas, and longer texts. Developed by **R.S.S**.

- A pure black interface with a clock, battery level, and a recurring contemplative message.
- A writing field that grows into a full-screen editor and keeps your draft when you leave.
- A local archive of Markdown memories. Read, share, or delete them from the app.

## Privacy

Eschatía works entirely offline. Drafts and memories stay in the app’s local storage. There are no accounts, analytics, or cloud sync. Export uses Android’s share sheet to send the original Markdown file to the destination you choose.

## Build and install

Install a JDK 17 or newer, Android SDK Platform 36, and Android SDK Build-Tools 37.0.0. Set `ANDROID_SDK_ROOT` to your SDK directory, then run:

```sh
./build.sh
```

The build script signs `build/Eschatia.apk` with a local key. On Android 11 or newer, download the signed APK from [GitHub Releases](https://github.com/Rique95/Eschatia/releases) and open it to install. You can also install a local build with `adb install build/Eschatia.apk`. Updating an existing installation requires an APK signed with the same key.

## License

The app is licensed under the MIT License. The bundled Cantarell typeface is distributed under the SIL Open Font License 1.1, included alongside the font.

## F-Droid

Eschatía is being prepared for F-Droid. The build uses OpenJDK and Android SDK tools, with no bundled runtime libraries. Run `./build.sh --unsigned` to produce `build/Eschatia-unsigned.apk` without a signing key. The [F-Droid build recipe](.fdroid.yml) can be submitted as `metadata/br.app.eschatia.yml` in fdroiddata. Store copy and icons are available in English and Brazilian Portuguese under [Fastlane metadata](fastlane/metadata/android).

F-Droid would sign its own build. Android requires matching signing certificates to update an installed app in place.
