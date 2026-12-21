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

- **ALAC playback** — bundled the Jellyfin FFmpeg decoder extension
  (`org.jellyfin.media3:media3-ffmpeg-decoder`, matching Media3 1.6.1) with
  extension renderers enabled. Apple Lossless `.m4a` files (and other formats
  the platform MediaCodec can't decode) now play with sound instead of
  silently.
- **Next-track preload** — the next song is prepared ahead of time in the
  ExoPlayer playlist, so manual next and auto-advance don't cold-start the
  extractor and decoder. Includes an end-of-queue guard so the last track
  doesn't replay, and next-track album art is preloaded too.
- **Instant UI on track change** — title, art, and color update immediately
  when you press next instead of waiting for the decoder to become ready,
  and the cover pager no longer smooth-scrolls over the old artwork.
- **Wrong-thread crash fix** — the player is pinned to the main looper, all
  mutators are marshaled to the main thread, and off-main getters read cached
  playback state. Fixes `IllegalStateException: Player is accessed on the
  wrong thread` on track change.
- **Performance audit fixes**
  - Album-art decode capped (512px thumbnails, 1024px player art) with disk
    caching, instead of re-decoding full-size embedded pictures every track
    change.
  - Shared thread pool for palette extraction instead of a raw thread per
    row bind.
  - Genre cover query limited to one row; queue updates only the changed
    rows instead of rebinding everything.
  - Removed unused dependencies and ~500 lines of dead code; fixed inert
    ProGuard rules.
- **Crossfade removed** — the MediaPlayer-based crossfade player, its
  setting, and related code are gone; playback always uses ExoPlayer (so
  ALAC works in every mode). Play/pause audio fade is kept.
- **CI APK builds** — GitHub Actions builds both a stable (release) and a
  debug APK on every push, uploaded as workflow artifacts.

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
