# BTD Toolbox
a fully featured mod maker and .jet editor for BTD5 and BTD Battles

![Toolbox logo](https://media.discordapp.net/attachments/231001909442379776/620116877515161611/ReadmeBanner.png)

## Windows and Android builds
The [build workflow](.github/workflows/build.yml) runs both builds in parallel on pushes, pull requests and manual runs. In **Actions → Build Windows and Android**, open a run and download the ZIP you want under **Artifacts**:

- **BTDToolbox-Windows-Release** — extract all files together and run `BTDToolbox.exe` (.NET Framework 4.7.1 or newer).
- **BTDToolbox-Android-ARM64-ARM32** — extract `app-debug.apk` and install it on either ARM architecture. This is a debug-signed test build.

## Android (ARM64 and ARM32)
The [Android port](android/README.md) runs on Android 7.0 and newer. One APK supports both `arm64-v8a` and `armeabi-v7a`. Import a `.jet` with the Android file picker, edit and validate a private copy, and export a new `.jet`. Projects for BTD5, BTD Battles, and Bloons Monkey City can export changed game assets as NKHook `.nkh` archives; BTD5 projects can also import them. This conversion does not load NKHook code plugins. No root access or Windows installation is required.

## Downloading for Windows
1. Get the latest release [here](https://github.com/TDToolbox/BTDToolbox/releases)
2. Extract the archive into an empty folder
3. Run ``BTDToolbox.exe``

## Usage on Windows
In this section youll learn how to use BTD Toolbox
### Creating/Opening a project
To create a project, click ``File -> New -> Project from .jet``
Or alternatively, if you already have a project, ``File -> Open -> Existing project``

### Creating a mod
Now you should see a new "JetViewer" window. In here is where youll find all of the .json files for the game.
You can use ``CTRL+F`` to search for folders in the JetViewer's treeview.
Expand the project tree until you reach a file you need.
Double click on any .json file in the file view to open the json editor.
The json editor will check to make sure your json is valid.
if your json is valid, youll see this:

![Valid Json](https://media.discordapp.net/attachments/231001909442379776/620355121703813120/unknown.png)

otherwise, youll see this:

![Invalid Json](https://media.discordapp.net/attachments/231001909442379776/620355210640097280/unknown.png)

### Testing a mod
Awesome! You've changed the files and want to see the result, sweet!
To test, ensure you only have **ONE** JetViewer window open. This window's project will be compiled for the testing.
Now, simply click ``Launch`` on the main window's menu bar.

![Launch Button](https://media.discordapp.net/attachments/231001909442379776/620354734972338186/unknown.png)

Your mod will be compiled into a .jet and the game will be launched with your mod.
If you dont have a backup of your .jet, the program will save one in the ``Backups`` folder regardless if its a legitemate .jet or not.

### Exporting a mod
Want to share your mod? Soon there will be a patch launcher for multi-mod support and easy mod installation, but until then,
Click on "Save .jet" (CTRL+S) in the JetViewer window and then pick a spot to export the .jet
Give out your modded .jet to whomever and have them place it into their game's files.

### Export options

Use the **Export ▼** button or **File → Export** menu. **Full project .jet** keeps the existing complete-project export. **Changed files vs ZIP/JET or folder** compares project files byte-for-byte with a selected archive or folder and writes only changed/added files to a ZIP. **Asset bundle (.jet)** uses the same comparison but writes those changed/added files into a project-named `.jet`, using the game's configured Jet password (BTD5/BMC use the standard Toolbox password; Battles uses the project's password). Deleted files are not included. A password-protected reference `.jet` must be readable with that password.

### Create NKHook .nkh asset mods

In a BTD5 project, use **File → Import NKHook .nkh mod assets...** to bring a current NKHook `.nkh` archive into the project. Toolbox copies game files under `Assets/` into their matching paths, including JSON, `.xml`/`.rxml`, sprites, textures, and other assets. It skips `modinfo.json` and files outside `Assets/`. Confirm before any same-path files are replaced, then choose **Export ▼ → Full project .jet...** to build the vanilla BTD5 `.jet`.

For BTD5, BTD Battles, and Bloons Monkey City projects, use **File → Export changed assets as .nkh...** to package changed and added game assets from `Assets/` with the required `modinfo.json`; fill in the mod name, version, author and description. This works with projects imported from `BTD5.jet` or either game's `data.jet`. Deleted files are not represented in an NKHook asset archive. The `.nkh` container is generated for all three project profiles, but the target game's or loader's support for specific assets must be verified separately. This bridges game assets only: NKHook plugin DLLs, native code, and loader behavior are not converted.

**How runtime mod loading is separate:** BTD5 would need a version-compatible Windows loader/launcher that starts the game with a patcher/runtime, discovers and validates `.nkh` packages, reads their manifests, applies asset overrides in a defined load order, and exposes the NKHook plugin API for code mods. A project like BTD5Patcher illustrates the native patcher/injection part; it is not included in Toolbox. Supporting this safely also requires game-version checks, explicit compatibility and trust policies for executable plugins, and maintenance when the game changes. The current converter only prepares asset archives—it does not install a loader, inject code, or execute plugins. Android does not gain runtime loading from this feature either.

## Debugging & Future features
There are still unfinished features inside, so you might encounter bugs. Let us know if you find any

## Learn how to make mods for BTD games:
The devs of BTD Toolbox made a modding tutorial series on YouTube, to teach you how to make mods! You can find it [here](https://www.youtube.com/watch?v=nY9Cfe2O_XI&list=PLWFKnf1pcvUuGt2UQO7E5xNfVdn-IY_AQ&index=3&t=1s)

## Help
Need help? You can ask for help [here](https://discord.gg/jj5Q7mA), all of the developers for the program can be found here.
