# TeleStream

Android Mobile, Tablet, and Android TV media player for streaming Telegram videos and audio via TDLib, Media3 ExoPlayer, and LibVLC fallback.

## Compile APK on GitHub (GitHub Actions)

This repository includes `.github/workflows/android-build.yml`, which automatically compiles `app-debug.apk` on every push to `main`/`master`, pull request, or manual trigger from the **Actions** tab.

1. Push this project to GitHub.
2. *(Optional)* To bake your Telegram API credentials into the GitHub-compiled APK, open **Settings -> Secrets and variables -> Actions** in your GitHub repository and add:
   - `TELEGRAM_API_ID` (numeric ID from [my.telegram.org](https://my.telegram.org))
   - `TELEGRAM_API_HASH` (API hash from [my.telegram.org](https://my.telegram.org))
3. *(Optional)* To also compile a signed release APK (`app-release.apk`), add:
   - `KEYSTORE_BASE64` (base64-encoded `.jks` keystore with key alias `upload`)
   - `STORE_PASSWORD`
   - `KEY_PASSWORD`
4. Open the **Actions** tab -> **Build Android APK** -> choose your APK under **Artifacts**:
   - **`telestream-tv-32bit-apk` (~55 MB)**: Recommended for most Android TVs & TV sticks (Amazon Fire TV Stick, Google Chromecast HD, Xiaomi Mi Box, smart TVs).
   - **`telestream-tv-phone-64bit-apk` (~59 MB)**: Recommended for 64-bit devices (Nvidia Shield, Chromecast 4K, Fire TV Cube 3rd Gen, Android phones/tablets).
   - **`telestream-universal-apk` (~125 MB)**: Universal installer that includes all architectures.

## Compile APK Locally

```bash
# 1. Decode the included debug keystore (first time only)
base64 -d debug.keystore.base64 > debug.keystore

# 2. Configure Telegram API credentials
cp .env.example .env
# Edit .env with your TELEGRAM_API_ID and TELEGRAM_API_HASH

# 3. Build the Debug APK
chmod +x gradlew
./gradlew :app:assembleDebug
```

The compiled APK will be generated at:
`app/build/outputs/apk/debug/app-debug.apk`
