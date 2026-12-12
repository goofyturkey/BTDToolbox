# BTD Toolbox for Android

An offline Android port of the JetViewer and JSON editing workflow for BTD5, BTD Battles and Bloons Monkey City. It uses Android views and the system document picker instead of WinForms, Steam paths and the Windows shell. The Windows solution builds separately.

**Android 7.0 (API 24) or newer.** Install the **same APK** on ARM64 (`arm64-v8a`) and ARM32 (`armeabi-v7a`). The app, Zip4j and Gson compile to DEX bytecode; there are no ABI-specific `.so` files, NDK requirements or split APKs. Android runs that bytecode on the device's own runtime. An x86 emulator also works for development.

## Install or build

- In GitHub Actions, open a successful [Build Windows and Android](../.github/workflows/build.yml) run, download `BTDToolbox-Android-ARM64-ARM32` under **Artifacts**, extract the ZIP, and open `app-debug.apk` on the device. This is a test build, not a store release.
- Or open **this `android/` directory** in Android Studio with JDK 17, SDK Platform 36 and Build Tools 35.0.0 installed. From the repository root, the equivalent command line is:

  ```sh
  cd android
  ./gradlew :app:testDebugUnitTest :app:assembleDebug
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

  Use `gradlew.bat` on Windows. Set `ANDROID_HOME` to the SDK directory if Android Studio hasn't generated `local.properties`. The first build downloads Gradle and dependencies. No separate ARM build flags are needed.

Export projects before uninstalling or switching signing keys. Debug builds from different machines or CI runs may have different keys. For distribution, generate a signed APK in Android Studio with a stable private key kept outside the repository.

## Edit a mod

1. Tap **Import .jet**, select an archive you have access to, name the project and choose the game. For BTD5 (`BTD5.jet`) and BMC (`data.jet`), leave the password blank to use the desktop Toolbox default. For encrypted Battles (`data.jet`) or a custom archive, enter its password. Plain ZIP-format archives also work. Passwords entered in the form are not stored.
2. Open folders or search by any part of a path. The project menu adds files, creates JSON, validates the saved JSON files, or renames/deletes the project. The menu next to a file can duplicate, rename or delete it. Paths are relative to the archive root.
3. Tap a UTF-8 file to edit it. `.json`, `.tower`, `.bloon`, `.weapon` and `.upgrades` get live JSON validation, **Format**, and **EZ edit** for common tower, bloon and card fields. Tap an error to jump to its position. **Find** also supports literal replace-all. **Save** commits the file to the local project, not to the input `.jet`. JSON edits must be syntactically valid; this is not a game-schema check.
4. **Changed** lists edits, additions and deletions anywhere in the project. Use the file menu to view the original or restore an edited/deleted imported file. Renaming an imported file is recorded as a deletion plus an addition.
5. **Export .jet** compiles a new archive. Encryption defaults to the imported archive's setting. Re-enter a custom password if needed, then choose a destination. Transfer between Android and desktop via `.jet`, not a `.toolbox` file containing PC-specific paths.

## Storage and scope

- The app requests no network, broad storage or root permissions. Each project keeps the **decrypted** imported contents and local revisions in app-private storage. Clearing app data or uninstalling removes these copies. The imported document is never written back to.
- Like `BTDToolbox/ZipForm.cs`, game exports use traditional PKZIP encryption (`ZipCrypto`), not AES. This is for compatibility, not secure storage. Split archives and other encryption methods are not supported. Repacking preserves relative paths and unedited file contents, not ZIP comments, timestamps or compression details.
- Import limits: 256 MiB archive, 512 MiB expanded and 16,000 entries. The text editor and validator are limited to 2 MiB per file. Larger and binary assets are carried through on export. Allow free space for a temporary archive during import/export.
- This edits archives you supply. It does **not** replace files in other apps' private storage, install mods, launch the game, or port the desktop Steam, NKHook, save, Flash, or password recovery utilities.

## Quick device check

Run on each ABI (check `adb shell getprop ro.product.cpu.abilist`). On an empty library, tap **Try a sample project**. Search `Beacon`, use **EZ edit** to change `BaseCost`, save and reopen the project. Check **Changed**, export, and import the result as another project. Verify the new value and try **Restore original** in the first project. The sample is synthetic, not playable game data. The JVM tests under `app/src/test` exercise the same import, validation, revision and export code without requiring a device or any game files.
