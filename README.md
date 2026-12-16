# Glint ✦

**Point your camera at any price. See it in your currency instantly — and get an honest, on‑device AI opinion on whether it's worth it.**

<p>
<img src="app/screenshots/1_scan.png" width="24%"> <img src="app/screenshots/3_result_verdict.png" width="24%">
<img src="app/screenshots/5_onboarding.png" width="24%"> <img src="app/screenshots/6_history_rows.png" width="24%">
</p>

*(Screenshots are rendered by the test suite from the real UI code.)*

## What it does

| | |
|---|---|
| **Live scanning, offline** | CameraX + ML Kit's bundled text model read prices at ~15–25 fps with no internet. A custom parser handles `₹1,25,000`, `Rs. 450/-`, `MRP 499`, `1.299,00 €`, `S$12.90`, `3,000円`, OCR slips like `1,O99`, and ignores weights, dates, phone numbers and barcodes. A tracker smooths detections across frames so tags glide instead of flicker. |
| **Smart currency detection** | Unambiguous symbols (₹, S$, €, RM…) are used directly. Ambiguous ones (`$`, `¥`, `kr`) resolve using your scanning currency. "Detect when abroad" switches it automatically from the mobile network's country — no internet or location permission needed. |
| **"Is it worth it?" AI** | **Gemma 4 E4B** (Google, Apache 2.0) runs fully on the phone via LiteRT‑LM on the GPU. It looks at the photo *and* the price, and returns a verdict, a 0–100 value score, a typical price range, its reasoning and a tip. Output is JSON‑constrained so it never breaks the UI. |
| **Liquid glass UI** | Real refraction (AGSL shaders, Android 13+) over the live camera feed, continuous‑curvature corners, spring animations, Instrument Serif + Inter Tight. |
| **Haptics & sound** | Rich haptic primitives (tick on lock, swell for good deals, thud for rip‑offs) and synthesised glass sounds. |
| **History & widget** | Every scan is saved on‑device with its photo and verdict, searchable. Home‑screen widget shows your currency pair. |
| **Self‑updating** | Exchange rates refresh when online (bundled snapshot as offline fallback). The app checks this repo's GitHub Releases, verifies the APK's SHA‑256 and installs it via Android's installer. |

## Honest limitations

- **The AI's price knowledge is from training data** (roughly a year+ old) and it can't see live prices. It's a sharp second opinion, not a price comparison site. Confidence is shown on every verdict.
- **Exchange rates are only as fresh as your last connection.** The screen always shows how old they are.
- **The ₹ symbol is sometimes misread by OCR.** Glint compensates using "MRP", "Rs", "/-" and your scanning currency, but if a bare number appears, check the "from" currency chip.
- **First AI answer after opening takes longer** (~5–10 s to load the model onto the GPU); later answers are faster.
- Android only (min Android 12; liquid‑glass refraction needs Android 13+, otherwise frosted glass).

## Install

1. Open the latest [Release](../../releases/latest) on your phone and download `Glint-….apk`.
2. Allow your browser to install apps when asked, then install.
3. In the app: allow the camera, then (on Wi‑Fi) tap **Set up the AI** to download the 3.5 GB model once.

## Building

```bash
./gradlew :app:testDebugUnitTest   # 60+ unit tests + screenshot rendering
./gradlew :app:assembleDebug
```

Requires JDK 21 and Android SDK platform 37.2. Data generators: `tools/gen_currencies.py` (currency catalog + rate snapshot), `tools/gen_sounds.py` (UI sounds), `tools/gen_test_scene.py` (screenshot test image).

### Releases & self‑update

Every push to `main` runs `.github/workflows/build.yml`, which tests, bakes in fresh rates, signs, and publishes a Release named `Glint-1.0.N-codeN.apk`. Installed apps compare `N` against their own version.

Releases must always be signed with the **same key**, provided via four repository secrets: `GLINT_KEYSTORE_BASE64`, `GLINT_KEYSTORE_PASSWORD`, `GLINT_KEY_ALIAS`, `GLINT_KEY_PASSWORD`. Keep a private backup of the keystore — if it's lost, existing installs can't update.

## Privacy

Camera frames, scans and AI analysis never leave the device. Network is used only for: exchange rates (open.er-api.com, fallback jsDelivr), update checks (api.github.com), and the one‑time model download (huggingface.co).

## Credits

Gemma 4 © Google (Apache 2.0) · LiteRT‑LM · ML Kit · CameraX · [Kyant backdrop](https://github.com/Kyant0/AndroidLiquidGlass) · Rates by ExchangeRate‑API · Fonts: Inter Tight, Instrument Serif (OFL).
