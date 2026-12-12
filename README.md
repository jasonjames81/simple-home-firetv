# Simple Home for Fire TV

A plain home screen for a Fire TV Stick: a clock, a row of your installed apps, and a button to reach Amazon's own screen. No ads or suggested shows.

Fire OS does not allow another launcher to replace its home screen, and it delays apps that try to open over it. Simple Home gets around that by drawing its app row in a window on top of Amazon's screen. Tested only on a Fire TV Stick 4K (1st gen, Fire OS 6).

## Install

Turn on ADB Debugging on the stick, then from a computer on the same Wi-Fi:

    adb connect <stick address>:5555
    adb install simple-home.apk
    adb shell appops set local.homeredirect GET_USAGE_STATS allow
    adb shell appops set local.homeredirect SYSTEM_ALERT_WINDOW allow
    adb shell pm grant local.homeredirect android.permission.READ_EXTERNAL_STORAGE
    adb shell pm grant local.homeredirect android.permission.WRITE_EXTERNAL_STORAGE
    adb shell am start -n local.homeredirect/.StartActivity

To remove it, uninstall Simple Home in Settings > Applications.

## Updates

The app checks this repository's latest release about twice a day. When there is a newer version, the line at the bottom of the screen offers it. Apps from Unknown Sources must be on, and someone has to confirm the update on the TV. Android only accepts updates signed with the same key.

## Monthly cleanup

Lists app caches over 15 MB and leftover installer files in Download, and closes apps left running. Android does not let one app clear another's cache, so each app's settings page opens in turn and the screen says which buttons to press. The button turns yellow 30 days after the last cleanup.

## Permissions

- Usage access: to notice when Amazon's home screen opens
- Draw over other apps: to show the app row
- Internet: only to check for and download updates from this repository
- Storage: only to find and delete leftover installer files in Download
- App sizes and closing background apps: for the monthly cleanup
- Request installs: to hand an update to Android's installer

## Build and release

`build.sh` needs the Android build tools, a platform `android.jar` and a signing key described in `~/.config/simple-home/credentials.env` (`SIMPLE_HOME_KS`, `SIMPLE_HOME_PW`). Raise the version in `AndroidManifest.xml`, commit, then run `release.sh "what changed"`.
