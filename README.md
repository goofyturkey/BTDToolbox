# BTD Toolbox
a fully featured mod maker and .jet editor for BTD5 and BTD Battles

![Toolbox logo](https://media.discordapp.net/attachments/231001909442379776/620116877515161611/ReadmeBanner.png)

## Windows and Android builds
The [build workflow](.github/workflows/build.yml) runs both builds in parallel on pushes, pull requests and manual runs. In **Actions → Build Windows and Android**, open a run and download the ZIP you want under **Artifacts**:

- **BTDToolbox-Windows-Release** — extract all files together and run `BTDToolbox.exe` (.NET Framework 4.7.1 or newer).
- **BTDToolbox-Android-ARM64-ARM32** — extract `app-debug.apk` and install it on either ARM architecture. This is a debug-signed test build.

## Android (ARM64 and ARM32)
The [Android port](android/README.md) runs on Android 7.0 and newer. One APK supports both `arm64-v8a` and `armeabi-v7a`. Import a `.jet` with the Android file picker, edit and validate a private copy, and export a new `.jet`. No root access or Windows installation is required.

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

## Debugging & Future features
There are still unfinished features inside, so you might encounter bugs. Let us know if you find any

## Learn how to make mods for BTD games:
The devs of BTD Toolbox made a modding tutorial series on YouTube, to teach you how to make mods! You can find it [here](https://www.youtube.com/watch?v=nY9Cfe2O_XI&list=PLWFKnf1pcvUuGt2UQO7E5xNfVdn-IY_AQ&index=3&t=1s)

## Help
Need help? You can ask for help [here](https://discord.gg/jj5Q7mA), all of the developers for the program can be found here.
