<p align="center">
  <img src="app/src/main/ic_launcher-web.png" height="128">
  <h1 align="center">Retro Music Player — mehedi2580 fork 🎵</h1>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Platform-Android-green.svg">
  <img src="https://img.shields.io/badge/License-GPL%20v3-blue.svg">
</p>

## About

This is a personal fork of [RetroMusicPlayer](https://github.com/RetroMusicPlayer/RetroMusicPlayer),
the Material You local music player for Android. It keeps the upstream app,
design, and features, and adds playback and performance fixes that came from
real use on a POCO F4 — mainly ALAC files playing silently and a noticeable
lag on every track change.

All work in this fork happens on the `dev` branch. The ALAC fix was also
sent upstream as [PR #2103](https://github.com/RetroMusicPlayer/RetroMusicPlayer/pull/2103);
the rest is fork-only.

## What's different from upstream

This fork focuses on making Retro Music faster and more reliable than the
original app — smoother track changes, support for more audio formats like
ALAC, fewer crashes, and a leaner codebase with unused features removed.

## Download / build

APKs are built by CI on every push to `dev`:
[Actions → Build APK](https://github.com/mehedi2580/RetroMusicPlayer/actions)
→ latest successful run → `apks` artifact (stable + debug).

Notes:

- The stable APK uses the same application ID as the official app but a
  different signature, so uninstall the official app before installing it.
  The debug APK has a `.debug` suffix and installs alongside.
- To build locally (Java 21):

  ```bash
  ./gradlew assembleNormalRelease assembleNormalDebug
  ```

For the official release, use upstream:
[Play Store](https://play.google.com/store/apps/details?id=code.name.monkey.retromusic) ·
[F-Droid](https://f-droid.org/en/packages/code.name.monkey.retromusic/) ·
[GitHub Releases](https://github.com/RetroMusicPlayer/RetroMusicPlayer/releases)

## Credits

- Upstream project: [RetroMusicPlayer](https://github.com/RetroMusicPlayer/RetroMusicPlayer)
  by the Retro Music Player contributors — all original app code, design,
  and translations are theirs.
- FFmpeg decoder extension: [Jellyfin media3-ffmpeg-decoder](https://github.com/jellyfin/media3-ffmpeg-decoder).
- Fork changes by [mehedi2580](https://github.com/mehedi2580).

## License

GPLv3, same as upstream. See [LICENSE.md](LICENSE.md).
