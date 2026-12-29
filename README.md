# OriginGlass v2.0.0

Pure **system-level** native blur & glass enabler for **Vivo / iQOO OriginOS 6** — **No Root Required** (powered by **Shizuku**).

> **v2.0.0 Changelog:** Completely removed the separate overlay control center from v1.0.0! OriginGlass now modifies **only Vivo's built-in system settings** via typed `content insert` + `settings put` commands through Shizuku.

## Direct APK Download (v2.0.0)
- **[Download OriginGlass-v2.0.0.apk](https://github.com/Ligerbhai/OriginGlass/raw/main/releases/OriginGlass-v2.0.0.apk)**
- Signed with **APK Signature Scheme v1 + v2 + v3** (verified, zipaligned).
- **Zero `INTERNET` permission**, no overlay service, no accessibility service, no notification listener.

## System-Level Tweaks Included
| Setting | Namespace | Value | Purpose |
| --- | --- | --- | --- |
| `realtime_blur_state` | `system` | `1` | Force-enables Vivo's built-in SystemUI Gaussian blur & glow effect inside stock Control Center & Notification Shade (with explicit SystemUI reload). |
| `launcher_widget_support_blur` | `secure` | `1` | Unlocks native translucent blur behind OriginOS home screen widgets (with optional Launcher reload). |
| `disable_window_blurs` | `global` | `0` | Enables Android's native SurfaceFlinger cross-window GPU blur. |
| `accessibility_reduce_transparency` | `global` | `0` | Disables reduced transparency so panels don't fall back to solid grey. |
| `lock_screen_theme_id_os` (`time_view.glass`) | `secure` | `1` | *(Experimental)* Backs up your existing lock screen JSON and flips only the `glass` flag without touching font, layout, or colors. |
| `animator_duration_scale` / `transition_animation_scale` | `global` | `0.85` | *(Optional)* Snappier fluid transitions. |

Every tweak captures your exact original value (including absent keys) before writing, so **Revert** restores your device exactly.

## Honest Technical Note
Without root / LSPosed, Shizuku (`uid 2000`) **cannot** patch Vivo's closed `SystemUI` APK or edit read-only `ro.*` flags. On budget OriginOS 6 builds that still check `realtime_blur_state`, native Control Center blur & glow turn ON immediately. If a specific budget build strips the OriginOS 7 liquid refraction shader from `SystemUI`, use **Diag → Scan Blur Keys → Copy Report** to inspect the exact keys exposed on your model.
