# F-Player - Modern Offline Media Player

![Android](https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Hilt](https://img.shields.io/badge/Hilt-Dependency%20Injection-orange?style=for-the-badge&logo=google&logoColor=white)
![Media3](https://img.shields.io/badge/Media3-ExoPlayer-red?style=for-the-badge&logo=googleplay&logoColor=white)
![Clean Architecture](https://img.shields.io/badge/Clean-Architecture-blueviolet?style=for-the-badge)

<br />

## Test APK
A test APK is available for download via the GitHub Releases section.
👉 You can find the latest build under **Releases** on this repository to try out the app without building it locally.

**F-Player** is a modern, modularized media player built with **Kotlin** and **Jetpack Compose**, focused on local audio and video playback with a polished offline-first experience.

Designed with **Clean Architecture** principles, it features a robust playback engine powered by **Media3 (ExoPlayer)**, Google Cast support for both audio and video, seamless modular navigation, and advanced features like audio trimming and tag editing. This project serves as a showcase for modern Android development best practices.

---

<div align="center">
  <img src="https://github.com/user-attachments/assets/916a7469-82c9-49dd-81db-5f864ac0dadb" alt="Screenshot 1" width="24%"/>
  <img src="https://github.com/user-attachments/assets/bced2441-5117-4ef7-bffa-8a1e1f2734c6" alt="Screenshot 2" width="24%"/>
  <img src="https://github.com/user-attachments/assets/e4b2a4c1-f3fc-425b-9b35-2aa6f8fca1f2" alt="Screenshot 3" width="24%"/>
  <img src="https://github.com/user-attachments/assets/553d4558-60ce-4c07-99bc-05b70efa73a7" alt="Screenshot 4" width="24%"/>
</div>

---

<div align="center">
  <img src="https://github.com/user-attachments/assets/4d269786-cc94-42ba-908e-1210eb9c98f5" alt="Screenshot 5" width="24%"/>
  <img src="https://github.com/user-attachments/assets/aaa31e10-3d5a-4a02-98e2-d2ba84779c37" alt="Screenshot 6" width="24%"/>
  <img src="https://github.com/user-attachments/assets/df7fd80c-e7da-4878-b3d1-3860d3dbfbe9" alt="Screenshot 7" width="24%"/>
  <img src="https://github.com/user-attachments/assets/a745c80d-2a26-48fe-b61b-f18636d96ef0" alt="Screenshot 11" width="24%"/>
</div>

---

<div align="center">
  <img src="https://github.com/user-attachments/assets/3ed3cf11-4924-4168-8fbf-170c724c9c51" alt="Screenshot 9" width="24%"/>
  <img src="https://github.com/user-attachments/assets/f33c04a5-20ca-488a-8ebd-4c313cb7d3c3" alt="Screenshot 8" width="24%"/>
  <img src="https://github.com/user-attachments/assets/8bb5dc67-80ed-45c4-a344-26643cf24f84" alt="Screenshot 12" width="24%"/>
  <img src="https://github.com/user-attachments/assets/b3eca11c-eeb7-428a-83fc-db66eb9ae739" alt="Screenshot 10" width="24%"/>
</div>

---

## Project Overview

F-Player is an offline-first media player focused on a clean, modular architecture. It showcases:

* Feature-first modularization (each feature lives in its own Gradle module).
* Clean Architecture (data, domain, presentation layers per feature).
* Modern Android libraries: Jetpack Compose, Hilt, Media3 (ExoPlayer successor), Room, DataStore, KSP.
* Offline audio and video scanning/playback with Media3 + local metadata handling.
* Google Cast playback for local audio files and video files, including receiver artwork/metadata support.
* External playback entry points for opening supported local or streamed media from other apps.

---

## Modules

The project uses Gradle modularization. Key modules included in `settings.gradle.kts`:

```kotlin
rootProject.name = "MusicPlayer"
include(":app")
include(":core")

// Feature modules are organized under the 'features' directory
include(":features:library")
include(":features:player")
include(":features:playlist")
include(":features:settings")
include(":features:automix")
include(":features:trim")
include(":features:edit")
include(":features:video")
```

---

## Key Dependencies

The project uses a centralized version catalog. Selected versions used in the project:

* Kotlin
* Android Gradle Plugin (AGP)
* Jetpack Compose BOM
* Hilt
* Media3
* Room
* Coroutines
* Coil
* Google Cast SDK
* KSP
* accompanist-systemuicontroller

Refer to the `libs.versions.toml` for the full catalog.

---

## Architecture Decisions

### Clean Architecture (feature-first)

* Each feature module (`:features:player`, `:features:library`, etc.) contains `data`, `domain`, and `presentation` packages to enforce separation of concerns.
* `core` module holds cross-cutting concerns (DI setup, common models, utilities, theme, and UI components).

### Dependency Injection

* Hilt is used for DI across modules. Modules expose bindings through interfaces and rely on `@Module` + `@InstallIn` in `core`/feature modules.

### Media Playback

* Media3 (the modern successor to ExoPlayer) is used for playback and session management.
* Audio playback logic lives primarily in the `:features:player` module.
* Offline AutoMix is isolated in `:features:automix`: it analyzes local audio, caches profiles, plans cue/beat-aware overlaps, and coordinates a secondary player for mixing. Users can choose a persistent transition start percentage (50%, 70%, 80%, or 90%) or set per-track cues. BPM and loudness estimates are heuristic, so AutoMix uses a brief fallback blend or leaves normal playback intact when it cannot plan a safe transition; actual results vary by track and should not be treated as studio-grade beatmatching.
* Video playback is separated into the `:features:video` module, keeping video library, player screen, and video playback state isolated from the audio player.

### Casting

* Google Cast support allows audio files and video files to be sent to Cast receivers such as Android TV.
* Audio casting includes queue playback, receiver metadata, album artwork, and default artwork fallback when a track has no embedded album art.
* Video casting supports local and externally opened video media, with receiver metadata/artwork handling kept separate from the local player UI.

### Persistence & Settings

* Room stores user playlists and cached metadata.
* DataStore (preferences) stores persistent settings (theme, playback preferences).

### Build & Compiler Tooling

* KSP is used for code generation where needed (e.g., Room, other annotation processors) — ensure KSP version is compatible with the Kotlin version.

---

## Folder Layout (feature-first example)

```kotlin
app/
core/
 ├─ di/
 ├─ ui/
 └─ utils/
features/
 ├─ library/
 │   ├─ data/
 │   ├─ domain/
 │   └─ presentation/
 ├─ player/
 │   ├─ data/
 │   ├─ domain/
 │   └─ presentation/
 ├─ playlist/
 ├─ settings/
 ├─ video/
 ├─ edit/
 └─ trim/
```

Each feature follows the same `data/domain/presentation` pattern. Keeping public interfaces in `domain` and implementation details in `data`.