# IP Camera Viewer

Android starter project for discovering RTSP endpoints on the same Wi-Fi network.

## Current scope (0.9.0)
- Scans the Wi-Fi subnet for endpoints that answer RTSP OPTIONS (ports 554, 8554, 10554, 7070)
- Live view from an RTSP URL with optional username/password (libVLC, RTP over TCP)
- The last camera is remembered; its password is encrypted with an Android Keystore key
- Reconnects automatically after the picture drops

## Limitations
- ONVIF login by IP:port fetches the RTSP URL (no ONVIF auto-discovery)
- Video recording from the live view (saved to Movies/IPCameraViewer on Android 10+)
- Motion-triggered recording while the live view is on screen
- Video/audio codec support depends on the phone and libVLC

## Build on GitHub
1. Create a GitHub repository.
2. Upload/push all files from this folder to the repository.
3. Open the **Actions** tab.
4. Select **Android APK Build** and press **Run workflow** (or push to main/master).
5. Open the completed run and download the `IPCameraViewer-debug-apk` artifact.
6. Extract the artifact ZIP to get `app-debug.apk`.

## Build settings
- JDK 17
- Gradle 8.9
- Android Gradle Plugin 8.7.3
- compileSdk 35
- minSdk 26
