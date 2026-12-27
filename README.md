# iOSify

iOSify gives your Android phone an iPhone-style home screen, lock screen, Control Center and notifications. Your apps stay as they are, and you can switch back to Android anytime.

**[Download the latest APK](https://github.com/salman-321-user/iOSify/releases/latest)** (free, about 2 MB, Android 7.0 or newer)

<img src="art/linkedin_post.png" alt="Illustration of iOSify's lock screen, home screen and Control Center on three Android phones" width="540">

*Illustration based on the app's design. App icons on your phone will be your own.*

## Features

- **Home screen:** dock, folders, search, App Library, notification badges, and Calendar, Clock and Batteries widgets. Drag icons to rearrange them.
- **Lock screen:** clock, notifications, flashlight and camera. Your phone's own PIN or fingerprint still protects it.
- **Control Center:** brightness, volume, flashlight, music controls, Focus and more. Android doesn't let apps change some settings directly, such as airplane mode, so those buttons open the right settings page.
- **Notification Center and banners**
- **Status bar and gesture bar**, including on phones that use navigation buttons
- **Light, dark and automatic appearance**, with 7 wallpapers

## Install

1. Download the APK from the [latest release](https://github.com/salman-321-user/iOSify/releases/latest) and open it. Allow installs from your browser or file manager if Android asks.
2. Open iOSify, choose a wallpaper and tap **Convert to iPhone**.
3. Follow the steps to turn on the settings Android asks for.

**Is a switch greyed out?** Android does this for apps installed from an APK. Open **App Info**, tap **⋮**, choose **Allow restricted settings**, then try again.

To undo everything, open iOSify and tap **Back to Android**.

## Gestures

| To open | Do this |
| --- | --- |
| Home | Swipe up from the bottom |
| Recent apps | Swipe up from the bottom and hold |
| Control Center | Swipe down from the top-right corner |
| Notification Center | Swipe down from the top-left corner |

## Permissions and privacy

iOSify doesn't request internet permission.

| Access | Why it's needed |
| --- | --- |
| Accessibility | Shows the status bar, lock screen and Control Center over other apps. It only listens for app switches and can't read what is on your screen. |
| Notification access | Shows your notifications in the iOSify style |
| Default home app | Replaces the home screen |
| Modify system settings | Changes brightness and rotation lock from Control Center |

## Build from source

iOSify is written in Kotlin with Jetpack Compose. Open the project in a recent version of Android Studio and run the `app` configuration, or build from the command line:

```
./gradlew assembleDebug
```

## Report a problem

[Open an issue](https://github.com/salman-321-user/iOSify/issues) with your phone model, your Android version and what happened.

## Credits

iOSify uses the [Inter](https://rsms.me/inter/) font, under the [SIL Open Font License](app/src/main/assets/licenses/inter_ofl.txt).

iOSify is an independent project. It is not affiliated with, or endorsed by, Apple or Google.
