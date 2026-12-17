# CoreCompress — High-Efficiency Android Video Compressor

Fast, high-quality Android video compressor built with **Kotlin**, **Jetpack Compose (Material 3)**, **Media3 ExoPlayer**, and **Room**.

## Key Features
- **Two Compression Modes**: **Standard** (default, fast & universally playable) and **Ultra Saver** (maximum space reduction).
- **Smart Auto-Resolution**: Automatically picks **240p** when the selected video is higher than 240p, and keeps **Original** when the video is 240p or lower.
- **Select Resolution & Quality Screen**:
  - Original video thumbnail with built-in Play preview
  - Editable output filename, **Copy Metadata**, **Remove Audio**, and **0%–300% Audio Volume** slider with Reset
  - **Small Size / Balanced / High Quality / Custom** compression profiles
  - **Original Resolution**, **Custom Resolution**, **Custom File Size (MB)**, and dynamic aspect-ratio downscale presets (`1080p` down to `128p`)
  - **4-Second Quick Preview** & background compression with real-time progress and cancellation
- **Result Comparison & Export**: Built-in Before/After player toggle, automatic save to Gallery (`Movies/CoreCompress`), **Share**, and local compression history.

---

## Build Multi-ABI Release APKs with GitHub Actions

This repository includes `.github/workflows/build-apk.yml` so GitHub builds separate signed Release APKs for every CPU architecture automatically:
- `CoreCompress-arm64-v8a-release.apk` (64-bit ARM — modern Android phones)
- `CoreCompress-armeabi-v7a-release.apk` (32-bit ARM — older Android phones)
- `CoreCompress-x86_64-release.apk` (64-bit x86)
- `CoreCompress-x86-release.apk` (32-bit x86)
- `CoreCompress-universal-release.apk` (Universal APK for all devices)

### How to Download Release APKs
1. Push this repository to GitHub (`main` or `master` branch).
2. Open the **Actions** tab and click the latest **Build Android Release APKs** workflow run.
3. Scroll down to **Artifacts** and download **`CoreCompress-Release-APKs`**.

### Optional: Use Your Own Upload Keystore
To sign Release APKs with your permanent Play Store upload keystore, add these 3 secrets under **Settings → Secrets and variables → Actions**:
- `RELEASE_KEYSTORE_BASE64`: Base64-encoded `.jks` keystore (`base64 -w 0 my-upload-key.jks`) with key alias `upload`
- `STORE_PASSWORD`: Keystore password
- `KEY_PASSWORD`: Key password
