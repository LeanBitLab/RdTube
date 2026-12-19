### 💖 Support Our Work

As an open-source, community-funded project, we operate on a very limited budget. If RdTube helps you daily, please consider supporting us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org). Sharing RdTube with friends and family makes a huge difference!

## RdTube 1.1.0

---

### Added
- **Android TV Support (#33)**: A TV home with a navigation rail, card grid and focus ring, a D-pad controlled player, a TV settings screen with a grid column setting, and quality and download from the remote.
- **TV Login by QR Code**: Pair a TV with the Reddit login on your phone by scanning a QR code, or log in and out from the new Account category in TV settings.
- **Landscape Grid on Phones**: The phone feed now shows 3 columns in landscape.

### Changed
- **Smoother TV Playback**: The player renders on a TextureView so page changes scroll smoothly, and the player gives rotation back to the system when you leave it.
- **Wider Volume and Brightness Gestures**: The edge zones are wider and inset from the screen edge so they are easier to hit.

### Fixed
- **Scrolling During Gestures**: The pager no longer scrolls to the next video while you drag volume or brightness.
- **Play/Pause Delay**: The play and pause button now updates instantly.
- **Audit Fixes (#34)**: Fixed feed load-more cursors, Imgur images and hidden posts, turned off auto backup, merged duplicate OAuth token requests, asked for storage permission on old Android, cached thumbnails on disk and made the search header collapse with the finger.

---

### Downloads

| File | Description | Architecture |
| :--- | :--- | :---: |
| **`app-release.apk`** | Release APK for RdTube v1.1.0 | Universal (arm64-v8a, armeabi-v7a, x86_64) |
