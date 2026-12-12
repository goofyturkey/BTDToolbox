# BTD Toolbox for Android

An offline Android port of the JetViewer and JSON editing workflow for BTD5, BTD Battles and Bloons Monkey City. It uses Android views and the system document picker instead of WinForms, Steam paths and the Windows shell. The Windows solution builds separately.

**Android 7.0 (API 24) or newer.** Install the **same APK** on ARM64 (`arm64-v8a`) and ARM32 (`armeabi-v7a`). The app, Zip4j and Gson compile to DEX bytecode; there are no ABI-specific `.so` files, NDK requirements or split APKs. Android runs that bytecode on the device's own runtime. An x86 emulator also works for development.

## Install or build

- In GitHub Actions, open a successful [Build Windows and Android](../.github/workflows/build.yml) run, download `BTDToolbox-Android-ARM64-ARM32` under **Artifacts**, extract the ZIP, and open `app-debug.apk` on the device. CI artifacts use the repository's stable Android signing keystore; this is a test build, not a store release.
- Or open **this `android/` directory** in Android Studio with JDK 17, SDK Platform 36 and Build Tools 35.0.0 installed. From the repository root, the equivalent command line is:

  ```sh
  cd android
  ./gradlew :app:testDebugUnitTest :app:assembleDebug
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  ```

  Use `gradlew.bat` on Windows. Set `ANDROID_HOME` to the SDK directory if Android Studio hasn't generated `local.properties`. The first build downloads Gradle and dependencies. No separate ARM build flags are needed.

## Stable CI signing key

Every APK artifact produced by the trusted GitHub Actions build is signed with the same private keystore. The keystore is intentionally not committed. A repository maintainer must create one once and add these values under **GitHub → Settings → Secrets and variables → Actions**:

- `ANDROID_SIGNING_KEYSTORE_BASE64` — base64-encoded PKCS12 keystore file.
- `ANDROID_SIGNING_STORE_PASSWORD` — keystore password.
- `ANDROID_SIGNING_KEY_ALIAS` — alias used when the key was created.
- `ANDROID_SIGNING_KEY_PASSWORD` — key password.

For example, create a PKCS12 keystore with `keytool -genkeypair -v -keystore btdtoolbox-signing.p12 -storetype PKCS12 -alias btdtoolbox -keyalg RSA -keysize 2048 -validity 10000`, then base64-encode that file and enter the values directly into repository Actions secrets. Keep a secure offline backup of the keystore and passwords; if they are lost, future APKs cannot update installs signed by this key. Never commit or share the keystore in chat. The workflow deliberately fails before producing an APK when the secrets are missing. Forked and Dependabot pull requests run unit tests only because GitHub withholds secrets from them.

For local builds, set the same `ANDROID_SIGNING_KEYSTORE_PATH`, `ANDROID_SIGNING_KEYSTORE_TYPE=PKCS12`, and corresponding store/key password and alias environment variables before running Gradle. Without these variables, local debug builds use Android's machine-specific debug key and are not update-compatible with CI artifacts. The key is for test distribution, not Play Store publishing.

## Edit a mod

1. Tap **Import .jet**, select an archive you have access to, name the project and choose the game. For BTD5 (`BTD5.jet`) and BMC (`data.jet`), leave the password blank to use the desktop Toolbox default. For encrypted Battles (`data.jet`) or a custom archive, enter its password. Plain ZIP-format archives also work. Passwords entered in the form are not stored.
2. Open folders or search by any part of a path. The project menu adds files, creates JSON, validates the saved JSON files, or renames/deletes the project. In BTD5 projects it also offers NKHook `.nkh` asset import/export. The menu next to a file can duplicate, rename or delete it. Paths are relative to the archive root.
3. Tap a UTF-8 file to edit it. `.json`, `.tower`, `.bloon`, `.weapon` and `.upgrades` get live JSON validation, **Format**, and **EZ edit** for common tower, bloon and card fields. Tap an error to jump to its position. **Find** also supports literal replace-all. **Save** commits the file to the local project, not to the input `.jet`. JSON edits must be syntactically valid; this is not a game-schema check.
4. **Changed** lists edits, additions and deletions anywhere in the project. Use the file menu to view the original or restore an edited/deleted imported file. Renaming an imported file is recorded as a deletion plus an addition.
5. **Export .jet** compiles a new archive. Encryption defaults to the imported archive's setting. Re-enter a custom password if needed, then choose a destination. Transfer projects between Android and desktop via `.jet`, not a `.toolbox` file containing PC-specific paths.
6. In a BTD5 project, use **Project actions → Import NKHook .nkh mod** to copy game asset files from a current `.nkh` archive into their matching `Assets/` paths in the project. The app previews how many paths will be replaced before importing. To port edits back, choose **Export changed assets as .nkh**, enter the mod name/version (author and description are optional), and choose an output location. This exports saved, added or replaced files under `Assets/`—JSON, XML/RXML, sprites, textures and other game assets—and writes a fresh `modinfo.json`.

## Storage and scope

- The app requests no network, broad storage or root permissions. Each project keeps the **decrypted** imported contents and local revisions in app-private storage. Clearing app data or uninstalling removes these copies. The imported document is never written back to.
- Like `BTDToolbox/ZipForm.cs`, game exports use traditional PKZIP encryption (`ZipCrypto`), not AES. This is for compatibility, not secure storage. Split archives and other encryption methods are not supported. Repacking preserves relative paths and unedited file contents, not ZIP comments, timestamps or compression details.
- Import limits: 256 MiB archive, 512 MiB expanded and 16,000 entries. The text editor and validator are limited to 2 MiB per file. NKHook asset conversion imports files under `Assets/` up to 64 MiB each (JSON up to 2 MiB), with a 512 MiB total expansion cap. Allow free space for temporary copies.
- This edits archives you supply. It does **not** replace files in other apps' private storage, install mods, launch the game, or run NKHook's Windows plugin DLLs. The `.nkh` bridge ports game assets only; code-based mods need a loader compatible with the target game/platform. It also does not port the desktop Steam, save, Flash, or password recovery utilities.

## Quick device check

Run on each ABI (check `adb shell getprop ro.product.cpu.abilist`). On an empty library, tap **Try a sample project**. Search `Beacon`, use **EZ edit** to change `BaseCost`, save and reopen the project. Check **Changed**, export, and import the result as another project. Verify the new value and try **Restore original** in the first project. The sample is synthetic, not playable game data. The JVM tests under `app/src/test` exercise the same import, validation, revision and export code without requiring a device or any game files.
