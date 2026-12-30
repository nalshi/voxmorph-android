# VoxMorph AI — Real-Time Male-to-Female Voice Converter (Android)

Studio-quality, ultra-low latency real-time voice conversion app built with **Kotlin**, **Jetpack Compose**, **C++ NDK / Oboe (`AAudio`)**, **ONNX Runtime Mobile (NNAPI)**, and **Shizuku**, tuned for **Motorola Edge 30 Pro (Snapdragon 8 Gen 1, Adreno 730, Android 13/14 MyUX)**.

## Download Ready APK

- **[VoxMorphAI-v1.0.1-arm64.apk](https://github.com/nalshi/voxmorph-android/raw/main/releases/VoxMorphAI-v1.0.1-arm64.apk)** (`7.5 MB`, `arm64-v8a`, Android 8.0–14+, signed with APK Signature Scheme v2)

---

## Architecture

```
HW Mic (48 kHz Mono, Oboe AAudio LowLatency Exclusive)
  │
  ▼
Pre-Gain & Smooth NoiseProcessor (92 Hz HPF + Adaptive Gate/Expander)
  │
  ├──► Lock-free SPSC RingBuffer ──► ONNX Runtime Mobile (NNAPI FP16 / CPU) + YIN F0 Tracker + PostProcessor
  │                                       (active when a quantized RVC-lite / So-VITS `.onnx` model is imported)
  │
  └──► Built-in Zero-Latency Native C++ DSP (default out-of-the-box)
         • 3-head Hann-windowed granular pitch shifter with 4-point Hermite cubic interpolation
         • Feminine vocal formant sculpting EQ (chest-cut, warm body, vowel formant lift, silk LPF)
  │
  ▼
De-Esser (6.8 kHz dynamic attenuation) ──► Soft-Knee Vocal Compressor & Tanh Limiter
  │
  ▼
Output Monitor / Communication Route (Headset / Bluetooth SCO / Speaker Loopback)
```

---

## Key Features

- **Ultra-Low Latency Oboe Engine (`app/src/main/cpp/`)** — `AAudio` backend with `PerformanceMode::LowLatency`, lock-free SPSC ring buffers, zero audio-thread allocations, and live telemetry (Latency ms, RMS dBFS, XRuns, CPU Temp).
- **Immediate Out-of-the-Box Voice Conversion** — Built-in native C++ pitch + formant sculpting works immediately upon install with **zero model download required**.
- **ONNX Runtime Mobile + NNAPI (`VoiceConverter.kt`)** — Import any quantized `.onnx` voice conversion model (RVC-lite / So-VITS-SVC) via the in-app file picker. Prefers Snapdragon NNAPI (`USE_FP16`) with automatic ARM NEON CPU fallback.
- **Shizuku Integration (`ShizukuAudioRouter.kt` & `ShizukuAudioUserService.kt`)** — AIDL `UserService` running under ADB shell context (UID 2000) to grant AppOps, whitelist from Motorola MyUX Doze killing, inspect `AudioFlinger` / `dumpsys audio` / `tinymix`, and manage communication routes.
- **Draggable In-Game Floating HUD (`FloatingOverlayService.kt`)** — Lightweight native View overlay for PUBG Mobile: toggle Voice FX ON/OFF, switch presets (`Soft Girl`, `Natural Female`, `Anime / Cute`), and view live latency & CPU temperature.
- **Background Protection (`VoiceForegroundService.kt`)** — Uses `FOREGROUND_SERVICE_TYPE_MICROPHONE`, `PARTIAL_WAKE_LOCK`, and a battery optimization exemption prompt so MyUX does not kill the engine mid-match.

---

## Important Note on Non-Root Android 13/14 Virtual Microphone Routing

On **stock, non-rooted Android 13/14 (including Motorola MyUX)**, Android's SELinux and `AudioFlinger` policy enforce strict app-isolation: no third-party app (even with Shizuku/ADB shell privileges) can transparently overwrite another app's (`com.tencent.ig` / PUBG Mobile) hardware `AudioRecord` PCM stream without either root (`snd-aloop` / Magisk audio module) or a hardware loopback path.

VoxMorph AI handles this cleanly and honestly:
- **Zero memory injection** into PUBG Mobile (safe from anti-cheat flags).
- **Shizuku UserService** performs legitimate AppOps configuration, Doze whitelisting, `AudioSystem` probing, `tinymix` availability checks, and live `dumpsys audio` diagnostics.
- For feeding processed audio into PUBG Mobile on stock Android 13/14, use **Hear Yourself / Monitor Mode** with a TRRS 3.5mm/USB-C audio loopback adapter or acoustic speaker-to-mic routing (Bluetooth SCO route helper included).

---

## Build from Source

Requirements:
- JDK 17+ (or JDK 21)
- Android SDK (`platforms;android-35`, `build-tools;35.0.0`)
- NDK `26.3.11579264` & CMake `3.22.1`

```bash
./gradlew assembleRelease
```

The signed APK (`arm64-v8a`) is generated at:
`app/build/outputs/apk/release/app-release.apk`
