# Railizer

One-thumb vertical shooter for Android: slide a turret along a steel rail, auto-fire up at descending geometric blocks,
stack buffs mid-run, and spend scrap on permanent upgrades. Native Kotlin, custom `SurfaceView` game loop, no engine,
no external assets (all visuals are vector shapes drawn in code; all sound effects and music are synthesized at startup).

## Controls
- Touch and drag anywhere: the turret follows your thumb 1:1 along the rail (hold near a screen edge to keep drifting).
- Thumb down = firing. Lift your thumb = firing stops and the game drops into 20% bullet-time (a limited focus meter that recharges while you play).
- Pause button top-right, or the Back key.

## Getting the APK
Every push builds a debug APK in GitHub Actions: open the run under **Actions → Build APK** and download the
`railizer-debug-apk` artifact (unzip it, then sideload `app-debug.apk`).

Local build (needs JDK 17 and the Android SDK, API 34): `./gradlew assembleDebug` → `app/build/outputs/apk/debug/app-debug.apk`.

## Layout
- `game/Game.kt` — pure-Kotlin simulation (enemies, weapons, buffs, drone, director). No Android imports.
- `game/Meta.kt` — upgrades, modules, buffs, save-data `Profile`.
- `game/Renderer.kt` — all drawing (world, HUD, menus). `game/GameView.kt` — loop, input, screens.
- `game/SoundFx.kt` — procedural SFX (SoundPool, pitch-shifted for the hit-combo scale) and looping music.
