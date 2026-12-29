# OriginGlass

OriginOS 7-style **Liquid Glass Notification Blur** for budget **Vivo / iQOO** phones running **OriginOS 6 (Android 16)** — **No Root Required** (powered by **Shizuku**).

## Download APK (v1.0.0)
- **[Download OriginGlass-v1.0.0.apk (9.6 MB)](https://github.com/Ligerbhai/OriginGlass/raw/main/releases/OriginGlass-v1.0.0.apk)**
- Signed with **APK Signature Scheme v1 + v2 + v3** (verified, zipaligned).
- **Zero `INTERNET` permission** — 100% offline, private, no telemetry.

## Features
- **Real-Time Dual Blur Engine**
  - **Native GPU Blur (`FLAG_BLUR_BEHIND`)**: Zero-latency SurfaceFlinger cross-window blur behind the notification shade.
  - **Shizuku Frost Blur Fallback**: For budget OriginOS 6 phones where Vivo locks SurfaceFlinger blur at the firmware level, captures one downscaled frame transiently in RAM (`screencap -p` sampled at 1/14th scale + pure-Kotlin `StackBlur`) and discards it immediately on close. Never written to disk.
- **Reversible Native Shizuku Tweaks** (`uid 2000` shell, no root)
  - Snapshots exact original values (including absent keys) before writing so **Revert** restores your device exactly.
  - `disable_window_blurs = 0`
  - `accessibility_reduce_transparency = 0`
  - Optional fluid animation scales (`0.85x`)
- **OriginOS 7 Liquid Glass Shade & Quick Controls**
  - Custom `LiquidGlassDrawable` with translucent frosted fill, diagonal specular sheen, and refractive hairline border.
  - Live notifications via `NotificationListenerService` (swipe to dismiss, quick actions, tap to open, Clear All).
  - Quick toggles (Wi-Fi, Mobile Data, Bluetooth, Torch, Auto-Rotate, DND) + Brightness & Volume sliders.
  - Top-edge swipe trigger strip + Quick Settings tile (`OriginGlass`).
- **Privacy First**: **No `INTERNET` permission**, zero telemetry, `canRetrieveWindowContent="false"` on the optional Accessibility overlay.
- **OriginOS 6 Diagnostics**: Reads SoC, OriginOS build, RAM, peak refresh rate, `isCrossWindowBlurEnabled()`, and scans `getprop` / `settings` read-only for Vivo blur keys.

## Honest Technical Note
Without root / LSPosed, Shizuku (`uid 2000`) **cannot** patch Vivo's closed SystemUI APK or edit read-only `ro.*` build flags. That is why **OriginGlass** combines:
1. Safe reversible `settings global` blur unlocks via Shizuku, **AND**
2. A lightweight custom **Liquid Glass Notification Shade** with real blur that actually works on budget OriginOS 6 devices.

## Setup (No Root, No PC Needed)
1. Install **OriginGlass** APK on your phone (allow "Install unknown apps").
2. Install **Shizuku** (`moe.shizuku.privileged.api`) and enable **Developer options → Wireless debugging**.
3. Start Shizuku via Wireless debugging pairing.
4. Open **OriginGlass** → **Home**:
   - Grant **Shizuku Access**
   - Grant **Display Over Other Apps**
   - Grant **Notification Access**
   - *(Optional)* Enable **OriginGlass Top Overlay** in Accessibility so the trigger sits above the status bar.
5. Open **Tweaks** tab and apply **Enable Cross-Window Blur** & **Enable Glass Transparency**.
6. Tap **Start Glass Shade** on Home, or add the **OriginGlass** Quick Settings tile!
7. **OriginOS 6 Tip**: Set Battery → Unrestricted / Allow high background usage, turn on **Autostart**, and lock OriginGlass in Recents.

## Build from Source
```bash
cd OriginGlass
gradle assembleRelease
```
Output APK: `app/build/outputs/apk/release/app-release.apk`
