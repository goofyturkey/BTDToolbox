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
2. Open folders or search by any part of a path. The project menu adds files, creates JSON, validates the saved JSON files, or renames/deletes the project. BTD5 projects also offer NKHook `.nkh` asset import; all three game profiles offer `.nkh` asset export. The menu next to a file can duplicate, rename or delete it. Paths are relative to the archive root.
3. Tap a UTF-8 file to edit it. JSON-like files get live JSON validation, **Format**, and **EZ edit** for common tower, bloon and card fields. **Format** pretty-prints JSON and XML/RXML; for other UTF-8 text it normalizes line endings while preserving content whitespace. Tap a JSON error to jump to its position. **Find** also supports literal replace-all. **Save** commits the file to the local project, not to the input `.jet`. JSON edits must be syntactically valid; this is not a game-schema check.
4. **Changed** lists edits, additions and deletions anywhere in the project. Use the file menu to view the original or restore an edited/deleted imported file. Renaming an imported file is recorded as a deletion plus an addition.
5. Tap **Export ▼** to choose **Full project .jet**, **Changed files vs ZIP/JET**, **Changed files vs folder**, or an **Asset bundle .jet** compared with an archive or folder. Comparisons include only changed and added project files; deletions are not represented. The changed-file option writes a ZIP, while an asset bundle is a project-named `.jet` and can use the imported game's ZIP encryption. Enter an archive password if the selected reference requires one. Full-project export still uses the imported archive's encryption setting. Choose a destination in the system picker. Transfer projects between Android and desktop via `.jet`, not a `.toolbox` file containing PC-specific paths.
6. In a BTD5 project, use **Project actions → Import NKHook .nkh mod** to copy game asset files from a current `.nkh` archive into their matching `Assets/` paths in the project. The app previews how many paths will be replaced before importing. To create a mod, choose **Export changed assets as .nkh** from the Export menu in a BTD5, Battles, or Monkey City project, enter the mod name/version (author and description are optional), and choose an output location. This exports saved, added or replaced files under `Assets/`—JSON, XML/RXML, sprites, textures and other game assets—and writes a fresh `modinfo.json`. The archive format is shared, but game/loader compatibility of individual assets is not guaranteed.

## Storage and scope

- The app requests no network, broad storage or root permissions. Each project keeps the **decrypted** imported contents and local revisions in app-private storage. Clearing app data or uninstalling removes these copies. The imported document is never written back to.
- Like `BTDToolbox/ZipForm.cs`, game exports use traditional PKZIP encryption (`ZipCrypto`), not AES. This is for compatibility, not secure storage. Split archives and other encryption methods are not supported. Repacking preserves relative paths and unedited file contents, not ZIP comments, timestamps or compression details.
- Import limits: 256 MiB archive, 512 MiB expanded and 16,000 entries. The text editor and validator are limited to 2 MiB per file. NKHook asset conversion imports files under `Assets/` up to 64 MiB each (JSON up to 2 MiB), with a 512 MiB total expansion cap. Allow free space for temporary copies.
- This edits archives you supply. It does **not** replace files in other apps' private storage, install mods, launch the game, or run NKHook's Windows plugin DLLs. The `.nkh` bridge ports game assets only; code-based mods need a loader compatible with the target game/platform. It also does not port the desktop Steam, save, Flash, or password recovery utilities.

## Quick device check

Run on each ABI (check `adb shell getprop ro.product.cpu.abilist`). On an empty library, tap **Try a sample project**. Search `Beacon`, use **EZ edit** to change `BaseCost`, save and reopen the project. Check **Changed**, export, and import the result as another project. Verify the new value and try **Restore original** in the first project. The sample is synthetic, not playable game data. The JVM tests under `app/src/test` exercise the same import, validation, revision and export code without requiring a device or any game files.
