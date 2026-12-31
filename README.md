# HM30 Viewer for Android

[Download the latest APK](https://github.com/ResizeValue/HM30-Viewer-Android/releases/latest/download/HM30-Viewer-Android.apk) · [All releases](https://github.com/ResizeValue/HM30-Viewer-Android/releases) · [Windows viewer](https://github.com/ResizeValue/HM30-Viewer)

An independent RTSP viewer for Android 8.0 and later. The app follows the system language and includes 14 translations. No account or internet connection is needed to watch video.

## Install and update

Download the APK above and open it on your phone. If you already have v1.0.0 or v1.1.0, install v1.2.0 or later over the existing app once. Keep the app installed to preserve settings.

Starting with v1.2.0, the viewer checks the latest stable release on GitHub at startup. It downloads newer APKs automatically over unmetered connections and asks first on metered networks. The update check runs separately from video playback. No dialog interrupts a live session. If a download finishes during playback, disconnect and use **Settings → Check for updates** or reopen the app.

Tap **Install** to hand a verified APK to Android. Android may ask you to allow installs from HM30 Viewer and confirm the update. You can decline and keep watching. If the camera Wi-Fi has no internet access, check for updates later on a connected network.

The app verifies the signed release manifest with the installed app’s certificate, then checks the file size, SHA-256 digest, package ID, signer and increasing version code before offering installation. Downloads are stored in private app cache. Debug builds do not contact GitHub.

## Watch video

1. Join the Wi-Fi network of the HM30 ground unit. If the phone warns that it has no internet access, stay connected. The ground unit must provide a Wi-Fi route to the camera.
2. Open HM30 Viewer and tap **Connect**. The address in the Wi-Fi row belongs to the phone. The viewer binds its connections to the selected Wi-Fi network while playing.
3. Automatic mode tries the last working feed, then the camera addresses 192.168.144.25 and 192.168.144.26 on port 8554. Paths include /main.264, /video1, /video2 and /ch01.264.
4. Under **Video source**, choose TCP or UDP or enter a numeric address such as `rtsp://192.168.144.25:8554/main.264`. The URL requires a port and path. Credentials are unsupported.
5. Tap the video or rotate to landscape for full screen. Tap again or use Back to return. Disconnect before leaving if you do not want playback to resume when returning to the app.

After a stall, the player makes up to three attempts to restore the last active stream. If Wi-Fi disappears, the viewer waits for Wi-Fi to return. The app stops video in the background.

## Rotation and settings

Tap **Rotate** at the top or in the lower left of full screen to switch between portrait and landscape on a phone. The override applies to the viewer. Under **Settings**, choose **Follow system rotation** to clear it. System rotation preferences remain unchanged.

Adjust brightness, contrast, saturation, image rotation by 180 degrees and mirroring in **Settings**. Changes are saved on the phone and do not affect camera output or recordings. Use **Reset picture** to restore defaults.

With video connected, open **Settings → Camera settings** to read SIYI controls over UDP port 37260. Only supported profiles and reported SD controls appear. Cameras with RTSP alone can still use the local picture adjustments. The viewer asks before changing camera stream settings or toggling SD recording. A stream change can interrupt playback. Photo capture saves to the camera SD card. Use **Refresh** to recheck the state after external changes.

## Build and check

Use JDK 17 or 21 and Android SDK 36. Run from the repository root on Windows.

```powershell
.\gradlew.bat :app:assembleRelease :app:lintRelease :app:assembleDebug
javac -d build/checks app/src/main/java/com/resizevalue/hm30/Streams.java checks/StreamsCheck.java
java -ea -cp build/checks com.resizevalue.hm30.StreamsCheck
javac -d build/checks app/src/main/java/com/resizevalue/hm30/SiyiCamera.java checks/CameraCheck.java
# Start a fresh fixture.py process before running this loopback-only check.
java -ea -cp build/checks com.resizevalue.hm30.CameraCheck
javac -d build/checks app/src/main/java/com/resizevalue/hm30/ReleaseInfo.java checks/UpdateCheck.java checks/SignRelease.java
java -ea -cp build/checks com.resizevalue.hm30.UpdateCheck
```

The debug package is x86_64 for emulator tests. The unsigned release supports arm64-v8a, armeabi-v7a and x86_64. Sign with Android SDK apksigner using the existing Android release keystore outside the repository. Preserve the package name and key and increment versionCode for upgrades.

For a local video smoke test, run `python fixture.py` with imageio-ffmpeg installed. In an Android emulator with Wi-Fi enabled, enter `rtsp://10.0.2.2:18554/test` over TCP. Use /hevc for H.265 or /drop to trigger interruptions. Confirm real frames appear, enter and exit full screen, and check for subsequent PLAY requests on interruption. The fixture listens on the host loopback interface only.

## Publish an update

Set a higher versionCode and a three-part versionName. Build the release, then sign the APK with the original key and verify it with apksigner. Place the signed file at `dist/HM30-Viewer-Android.apk`. Compile the checks above. Supply the PKCS12 password through a temporary HM30_SIGN environment variable and use the viewer alias. Run `java -cp build/checks com.resizevalue.hm30.SignRelease dist VERSION_CODE VERSION_NAME KEYSTORE_PATH` with the values from the APK. Clear the environment variable when finished.

Attach both the APK and `dist/HM30-Viewer-update.txt` to a draft GitHub release tagged `vVERSION_NAME`. Compare their hashes with the local files before marking the release as latest. Check anonymous downloads and test installation from an older build. Never publish the keystore or password.

## Playback library

The APK uses [VideoLAN LibVLC for Android](https://code.videolan.org/videolan/vlc-android) 3.7.8. The [Maven distribution](https://repo.maven.apache.org/maven2/org/videolan/android/libvlc-all/3.7.8/) is provided under [LGPL 2.1](https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html). The library is unmodified. Rebuild with a compatible replacement by changing the dependency in app/build.gradle.
