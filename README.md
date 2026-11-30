# M.S.J Status Converter

**9:16 · WhatsApp Status · 1080p & 720p Super HD**

Android app that converts any video into a WhatsApp-status-ready 9:16 vertical MP4
(H.264 + AAC) with three layout modes and two quality presets.

Built by **M.S.J**.

## Features

| Feature | Details |
|---|---|
| **Resolutions** | 1080 × 1920 (**Super HD**) · 720 × 1280 (**HD**), both 9:16 |
| **Quality modes** | **Best Quality** (max bitrate) · **WhatsApp HD** (tuned 5/3 Mbps + 1s keyframes so WhatsApp's transcoder keeps full 1080p/720p) · **Low Size** (tiny file — guaranteed real re-encode, never transmux) — all with live estimated-size preview and input→output resolution readout |
| **Layout modes** | **Crop Fill** (no blur, fills 9:16) · **Fit + Bars** (no blur, black bars) · **Blur BG** (video stays sharp, only backdrop blurred) |
| **Encoding** | H.264 video + AAC audio, 30 fps, hardware-accelerated via AndroidX Media3 Transformer |
| **Blur background** | Custom GLES 2.0 shader (`BaseGlShaderProgram`) — box-blurred, darkened backdrop behind the fitted video; foreground sampled sharp in every mode |
| **Anti-blur uploads** | Mild unsharp-mask pass on the video itself + upload-tuned encoding (conservative settings that no device encoder rejects) in WhatsApp HD / Low Size modes — survives WhatsApp's transcoder without washing out |
| **Post-conversion compression** | **Make it smaller** — after conversion, re-encode the finished 9:16 file at Compact (~1.8 Mbps) or Ultra Small (~1.0 Mbps) with live size estimates, chainable |
| **Output** | Saved to `Downloads/MSJ Status Converter` (gallery-visible), direct **WhatsApp** share button |
| **No uploads** | 100% on-device conversion, no internet permission, no ads |

## Requirements

- Android 8.0+ (API 26)
- Compile SDK 36, JDK 17

## Project layout

```
app/src/main/
├── java/com/msj/statusconverter/
│   ├── MainActivity.kt                    # entry point
│   ├── ui/
│   │   ├── ConverterScreen.kt             # Compose UI, picker, presets, progress
│   │   └── theme/Theme.kt                 # M.S.J dark theme
│   ├── converter/
│   │   ├── ConversionEngine.kt            # Media3 Transformer wrapper + progress polling
│   │   ├── ResolutionPreset.kt            # 1080p / 720p presets + fit modes
│   │   ├── FitBackgroundEffect.kt         # GlEffect: fit + black/blur background
│   │   └── FitBackgroundShaderProgram.kt  # GLES 2.0 shader program
│   └── util/
│       ├── VideoUtils.kt                  # MediaMetadataRetriever: meta + thumbnail
│       └── OutputStore.kt                 # MediaStore save + share intents
└── assets/
    ├── vertex_shader_identity_es2.glsl
    └── fragment_shader_fit_background_es2.glsl
```

## GitHub flow — build the APK in CI

The repo includes a GitHub Actions workflow (`.github/workflows/build-apk.yml`) that
builds and signs the release APK automatically. No local build needed:

1. **Create a repo** on GitHub and push this folder to it:
   ```bash
   git init
   git add .
   git commit -m "M.S.J Status Converter — initial"
   git branch -M main
   git remote add origin https://github.com/<you>/<repo>.git
   git push -u origin main
   ```
2. Open the **Actions** tab — the `Build APK` workflow runs on every push to `main`
   (and can be triggered manually via *Run workflow*).
3. When it finishes green, download **MSJ-Status-Converter-APK** from the run's
   *Artifacts* section — it contains the signed `app-release.apk`.
4. Install the APK on any Android 8.0+ device (enable *Install unknown apps*).

The CI job generates a fresh release keystore per run, so every artifact is properly
signed. Builds locally without env vars fall back to debug signing so Android Studio
users can still run the app from source.

## Stack

- Kotlin 2.2 · Jetpack Compose (Material 3) · AndroidX Media3 1.11.1
- AGP 8.13.2 · Gradle 8.13 (wrapper included)
- GitHub Actions: `ubuntu-latest` · Temurin JDK 17

---

© M.S.J — Status Converter v1.0
